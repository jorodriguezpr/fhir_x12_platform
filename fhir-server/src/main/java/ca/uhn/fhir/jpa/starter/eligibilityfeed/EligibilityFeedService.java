// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.eligibilityfeed;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.jpa.api.dao.DaoRegistry;
import ca.uhn.fhir.jpa.api.dao.IFhirResourceDao;
import ca.uhn.fhir.jpa.api.dao.IFhirSystemDao;
import ca.uhn.fhir.jpa.searchparam.SearchParameterMap;
import ca.uhn.fhir.jpa.starter.payer.Row;
import ca.uhn.fhir.rest.api.Constants;
import ca.uhn.fhir.rest.api.SortOrderEnum;
import ca.uhn.fhir.rest.api.SortSpec;
import ca.uhn.fhir.rest.api.server.IBundleProvider;
import ca.uhn.fhir.rest.api.server.SystemRequestDetails;
import ca.uhn.fhir.rest.param.TokenParam;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.r4.model.AuditEvent;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.DomainResource;
import org.hl7.fhir.r4.model.Endpoint;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.IdType;
import org.hl7.fhir.r4.model.InstantType;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Period;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.StringType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.support.CronExpression;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Synchronises an insurer's eligibility table into the FHIR store.
 *
 * <p>Every run reads the whole table. Members become Patients and each member-plan row a Coverage, identified by
 * {@code urn:eligibility-feed:<source>:member} / {@code :coverage} and tagged {@code urn:eligibility-feed|<source>}.
 * New records are created, records whose data changed are updated (the table wins for the fields it carries),
 * unchanged records are not touched. Coverages of this source that are no longer in the table are cancelled with an
 * end date of the sync day, unless that would end more than {@code max-end-percent} of the active ones. Each run is
 * recorded as an AuditEvent; schedules are kept on one Endpoint resource per source.
 */
public class EligibilityFeedService {

	private static final Logger ourLog = LoggerFactory.getLogger(EligibilityFeedService.class);

	public static final String RUN_TYPE_SYSTEM = "urn:payerdb:codes";
	public static final String RUN_TYPE_CODE = "eligibility-feed-run";
	public static final String EXT_SCHEDULE = "urn:eligibility-feed:schedule";
	public static final String EXT_LAST_RUN = "urn:eligibility-feed:last-run";
	static final String ENDPOINT_SYSTEM = "urn:eligibility-feed";

	private static final int PAGE = 500;
	private static final int BATCH = 200;
	private static final int MAX_LISTED_ERRORS = 50;

	private final EligibilityFeedProperties props;
	private final FeedSources sources;
	private final DaoRegistry daoRegistry;
	private final IFhirSystemDao<Bundle, ?> systemDao;
	private final FhirContext ctx;
	private final Set<String> running = ConcurrentHashMap.newKeySet();

	public EligibilityFeedService(EligibilityFeedProperties props, FeedSources sources, DaoRegistry daoRegistry,
			IFhirSystemDao<Bundle, ?> systemDao) {
		this.props = props;
		this.sources = sources;
		this.daoRegistry = daoRegistry;
		this.systemDao = systemDao;
		this.ctx = daoRegistry.getSystemDao().getContext();
	}

	public EligibilityFeedProperties properties() {
		return props;
	}

	public FeedSources sources() {
		return sources;
	}

	public boolean isRunning(String source) {
		return running.contains(source);
	}

	/** Outcome of one run. */
	public record RunResult(String source, String trigger, String user, Date start, Date end, String outcome,
			String message, Map<String, Integer> counts, List<String> errors) {}

	// ------------------------------------------------------------------ run

	/**
	 * Runs one sync now, in the calling thread.
	 *
	 * @param trigger "manual" or "scheduled"
	 * @param user    who started it (user name, or "scheduler")
	 */
	public RunResult run(String sourceName, String trigger, String user) {
		EligibilityFeedProperties.Source source = sources.get(sourceName);
		if (source == null) {
			throw new IllegalArgumentException("Unknown eligibility feed: " + sourceName);
		}
		if (!source.isEnabled()) {
			throw new IllegalStateException("Eligibility feed " + sourceName + " is disabled");
		}
		if (!running.add(sourceName)) {
			throw new IllegalStateException("Eligibility feed " + sourceName + " is already running");
		}
		Date start = new Date();
		Map<String, Integer> counts = new LinkedHashMap<>();
		for (String k : List.of("rows", "rejected", "patientsCreated", "patientsUpdated", "coveragesCreated",
				"coveragesUpdated", "coveragesEnded", "unchanged")) {
			counts.put(k, 0);
		}
		List<String> errors = new ArrayList<>();
		String outcome;
		String message;
		Endpoint endpoint = null;
		try {
			List<String> problems = source.problems();
			if (!problems.isEmpty()) {
				throw new IllegalStateException("Settings of " + sourceName + ": " + String.join("; ", problems));
			}
			endpoint = endpoint(source);
			markLastRun(endpoint, start);
			String warning = sync(source, counts, errors);
			if (warning != null) {
				outcome = "warning";
				message = warning;
			} else if (!errors.isEmpty()) {
				outcome = "warning";
				message = errors.size() + " row(s) could not be applied";
			} else {
				outcome = "success";
				message = "Eligibility is up to date";
			}
		} catch (Exception e) {
			ourLog.error("Eligibility feed {} failed", sourceName, e);
			outcome = "failed";
			message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
		} finally {
			running.remove(sourceName);
		}
		RunResult result = new RunResult(sourceName, trigger, user, start, new Date(), outcome, message, counts, errors);
		try {
			audit(result, endpoint);
		} catch (Exception e) {
			ourLog.error("Could not record the eligibility feed run", e);
		}
		ourLog.info("Eligibility feed {} ({}): {} - {} {}", sourceName, trigger, outcome, message, counts);
		return result;
	}

	/** @return a warning when coverages were not ended because of the safety limit, otherwise null */
	private String sync(EligibilityFeedProperties.Source source, Map<String, Integer> counts, List<String> errors)
			throws SQLException {
		String name = source.getName();
		Reference insurer = insurer(source.getInsurer());

		// 1. The table
		List<FeedRow> rows = new ArrayList<>();
		Set<String> presentKeys = new HashSet<>();
		Set<String> keys = new HashSet<>();
		for (FeedRow.Parsed p : readTable(source)) {
			counts.merge("rows", 1, Integer::sum);
			if (p.memberId() != null && p.planCode() != null) {
				presentKeys.add(p.memberId() + ":" + p.planCode());
			}
			if (p.row() == null) {
				reject(counts, errors, "Member " + nvl(p.memberId()) + ": " + p.error());
			} else if (!keys.add(p.row().coverageKey())) {
				reject(counts, errors, "Member " + p.memberId() + ", plan " + p.planCode() + ": listed more than once");
			} else {
				rows.add(p.row());
			}
		}

		// 2. What this feed wrote before
		Map<String, Patient> patients = load(Patient.class, name, r -> FeedMapper.identifierValue(r, FeedMapper.memberSystem(name)));
		Map<String, Coverage> coverages = load(Coverage.class, name, r -> FeedMapper.identifierValue(r, FeedMapper.coverageSystem(name)));

		// 3. Patients (one per member; the first row of a member gives the demographics)
		Map<String, FeedRow> members = new LinkedHashMap<>();
		rows.forEach(r -> members.putIfAbsent(r.memberId(), r));
		Map<String, String> patientIds = new HashMap<>();
		List<Write> patientWrites = new ArrayList<>();
		for (FeedRow r : members.values()) {
			Patient existing = patients.get(r.memberId());
			if (existing == null) {
				Patient p = new Patient();
				FeedMapper.applyPatient(p, r, name);
				patientWrites.add(Write.create(p, FeedMapper.memberSystem(name), r.memberId(), r, "patientsCreated"));
			} else {
				patientIds.put(r.memberId(), existing.getIdElement().getIdPart());
				Patient p = existing.copy();
				FeedMapper.applyPatient(p, r, name);
				if (FeedMapper.sameContent(ctx, existing, p)) {
					counts.merge("unchanged", 1, Integer::sum);
				} else {
					patientWrites.add(Write.update(p, r, "patientsUpdated"));
				}
			}
		}
		Set<String> failedMembers = new HashSet<>();
		write(patientWrites, counts, errors, (w, id) -> patientIds.put(w.row().memberId(), id),
				w -> failedMembers.add(w.row().memberId()));

		// 4. Coverages
		List<Write> coverageWrites = new ArrayList<>();
		for (FeedRow r : rows) {
			String memberPatient = patientIds.get(r.memberId());
			if (memberPatient == null) {
				if (!failedMembers.contains(r.memberId())) {
					reject(counts, errors, "Member " + r.memberId() + ": no patient record");
				}
				continue;
			}
			String subscriberPatient = patientIds.get(r.subscriberId());
			Reference member = new Reference("Patient/" + memberPatient);
			Reference subscriber = subscriberPatient == null ? null : new Reference("Patient/" + subscriberPatient);
			Coverage existing = coverages.get(r.coverageKey());
			if (existing == null) {
				Coverage c = new Coverage();
				FeedMapper.applyCoverage(c, r, name, member, subscriber, insurer);
				coverageWrites.add(Write.create(c, FeedMapper.coverageSystem(name), r.coverageKey(), r, "coveragesCreated"));
			} else {
				Coverage c = existing.copy();
				FeedMapper.applyCoverage(c, r, name, member, subscriber, insurer);
				if (FeedMapper.sameContent(ctx, existing, c)) {
					counts.merge("unchanged", 1, Integer::sum);
				} else {
					coverageWrites.add(Write.update(c, r, "coveragesUpdated"));
				}
			}
		}
		write(coverageWrites, counts, errors, (w, id) -> {}, w -> {});

		// 5. Members no longer in the table
		LocalDate today = LocalDate.now();
		long active = coverages.values().stream().filter(c -> c.getStatus() == Coverage.CoverageStatus.ACTIVE).count();
		List<Write> endWrites = new ArrayList<>();
		for (Map.Entry<String, Coverage> e : coverages.entrySet()) {
			if (!presentKeys.contains(e.getKey())) {
				Coverage c = e.getValue().copy();
				if (FeedMapper.end(c, today)) {
					endWrites.add(Write.update(c, null, "coveragesEnded"));
				}
			}
		}
		if (!endWrites.isEmpty() && endWrites.size() * 100L > source.getMaxEndPercent() * active) {
			return endWrites.size() + " of " + active + " active coverages are no longer in the table; that is more than "
					+ source.getMaxEndPercent() + "%, so none were ended. Check the table, then run again (or raise "
					+ "max-end-percent for this source).";
		}
		write(endWrites, counts, errors, (w, id) -> {}, w -> {});
		return null;
	}

	private static void reject(Map<String, Integer> counts, List<String> errors, String error) {
		counts.merge("rejected", 1, Integer::sum);
		errors.add(error);
	}

	// ------------------------------------------------------------------ reading

	private static Connection open(EligibilityFeedProperties.Source source) throws SQLException {
		Properties p = new Properties();
		if (source.getUsername() != null) {
			p.setProperty("user", source.getUsername());
		}
		if (source.getPassword() != null) {
			p.setProperty("password", source.getPassword());
		}
		try {
			Class.forName(source.getDriverClassName());
		} catch (ClassNotFoundException e) {
			throw new SQLException("JDBC driver not found: " + source.getDriverClassName(), e);
		}
		DriverManager.setLoginTimeout(15);
		return DriverManager.getConnection(source.getUrl(), p);
	}

	/** Result of a connection test: ok, what was found, or what is wrong. */
	public record TestResult(boolean ok, String message, Integer rows, String insurer) {}

	/**
	 * Checks a source without changing anything: the connection, the table and its required columns, the number
	 * of rows, and the insurance company.
	 */
	public TestResult test(String sourceName) {
		EligibilityFeedProperties.Source source = sources.get(sourceName);
		if (source == null) {
			throw new IllegalArgumentException("Unknown eligibility feed: " + sourceName);
		}
		List<String> problems = source.problems();
		if (!problems.isEmpty()) {
			return new TestResult(false, String.join("; ", problems), null, null);
		}
		String insurerName;
		try {
			Reference insurer = insurer(source.getInsurer());
			insurerName = insurer.getDisplay() == null ? insurer.getReference() : insurer.getDisplay();
		} catch (Exception e) {
			return new TestResult(false, e.getMessage(), null, null);
		}
		try (Connection conn = open(source); Statement st = conn.createStatement()) {
			Set<String> columns = new HashSet<>();
			try (ResultSet rs = st.executeQuery("SELECT * FROM " + source.getTable() + " WHERE 1 = 0")) {
				ResultSetMetaData md = rs.getMetaData();
				for (int i = 1; i <= md.getColumnCount(); i++) {
					columns.add(md.getColumnLabel(i).toLowerCase(Locale.ROOT));
				}
			}
			List<String> missing = FeedRow.REQUIRED_COLUMNS.stream().filter(c -> !columns.contains(c)).toList();
			if (!missing.isEmpty()) {
				return new TestResult(false, "The table " + source.getTable() + " has no column(s) " + String.join(", ", missing),
						null, insurerName);
			}
			int rows;
			try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + source.getTable())) {
				rs.next();
				rows = rs.getInt(1);
			}
			return new TestResult(true, "Connected; the table has the required columns", rows, insurerName);
		} catch (SQLException e) {
			return new TestResult(false, "Cannot read the table: " + e.getMessage(), null, insurerName);
		}
	}

	List<FeedRow.Parsed> readTable(EligibilityFeedProperties.Source source) throws SQLException {
		List<FeedRow.Parsed> out = new ArrayList<>();
		try (Connection conn = open(source);
				Statement st = conn.createStatement();
				ResultSet rs = st.executeQuery("SELECT * FROM " + source.getTable())) {
			ResultSetMetaData md = rs.getMetaData();
			Set<String> columns = new HashSet<>();
			for (int i = 1; i <= md.getColumnCount(); i++) {
				columns.add(md.getColumnLabel(i).toLowerCase(Locale.ROOT));
			}
			List<String> missing = FeedRow.REQUIRED_COLUMNS.stream().filter(c -> !columns.contains(c)).toList();
			if (!missing.isEmpty()) {
				throw new SQLException("The table " + source.getTable() + " has no column(s) " + String.join(", ", missing));
			}
			int n = 0;
			while (rs.next()) {
				Map<String, Object> m = new LinkedHashMap<>();
				for (int i = 1; i <= md.getColumnCount(); i++) {
					m.put(md.getColumnLabel(i), rs.getObject(i));
				}
				out.add(FeedRow.parse(new Row(m), ++n));
			}
		}
		return out;
	}

	/** All resources of a type that carry this source's tag, by their feed identifier. */
	private <T extends DomainResource> Map<String, T> load(Class<T> type, String source, Function<T, String> key) {
		SearchParameterMap map = new SearchParameterMap();
		map.add(Constants.PARAM_TAG, new TokenParam(FeedMapper.TAG_SYSTEM, source));
		IBundleProvider found = daoRegistry.getResourceDao(type).search(map, freshRequest());
		Map<String, T> out = new HashMap<>();
		for (int from = 0; ; from += PAGE) {
			List<IBaseResource> page = found.getResources(from, from + PAGE);
			for (IBaseResource r : page) {
				T t = type.cast(r);
				String k = key.apply(t);
				if (k != null) {
					out.put(k, t);
				}
			}
			if (page.size() < PAGE) {
				break;
			}
		}
		return out;
	}

	private Reference insurer(String insurer) {
		if (insurer.startsWith("Organization/")) {
			Organization o = daoRegistry.getResourceDao(Organization.class).read(new IdType(insurer), freshRequest());
			return new Reference("Organization/" + o.getIdElement().getIdPart()).setDisplay(o.getName());
		}
		int bar = insurer.indexOf('|');
		TokenParam token = bar < 0 ? new TokenParam(insurer) : new TokenParam(insurer.substring(0, bar), insurer.substring(bar + 1));
		SearchParameterMap map = SearchParameterMap.newSynchronous().add(Organization.SP_IDENTIFIER, token);
		List<IBaseResource> found = daoRegistry.getResourceDao(Organization.class).search(map, freshRequest()).getResources(0, 2);
		if (found.size() != 1) {
			throw new IllegalStateException("Insurance company " + insurer + (found.isEmpty() ? " was not found" : " matches more than one organization"));
		}
		Organization o = (Organization) found.get(0);
		return new Reference("Organization/" + o.getIdElement().getIdPart()).setDisplay(o.getName());
	}

	// ------------------------------------------------------------------ writing

	/** One create or update. {@code row} is null for coverages ended because they left the table. */
	private record Write(DomainResource resource, String system, String value, FeedRow row, String counter) {
		static Write create(DomainResource r, String system, String value, FeedRow row, String counter) {
			return new Write(r, system, value, row, counter);
		}

		static Write update(DomainResource r, FeedRow row, String counter) {
			return new Write(r, null, null, row, counter);
		}

		boolean isCreate() {
			return system != null;
		}

		String label() {
			if (row != null) {
				return "Member " + row.memberId() + (resource instanceof Coverage ? ", plan " + row.planCode() : "");
			}
			return resource.fhirType() + "/" + resource.getIdElement().getIdPart();
		}
	}

	private interface Done {
		void accept(Write w, String id);
	}

	/** Writes in transactions of {@link #BATCH}; a batch that fails is retried one by one to find the bad record. */
	private void write(List<Write> writes, Map<String, Integer> counts, List<String> errors, Done done,
			java.util.function.Consumer<Write> failed) {
		for (int i = 0; i < writes.size(); i += BATCH) {
			List<Write> batch = writes.subList(i, Math.min(writes.size(), i + BATCH));
			try {
				apply(batch, counts, done);
			} catch (Exception batchError) {
				for (Write w : batch) {
					try {
						apply(List.of(w), counts, done);
					} catch (Exception e) {
						failed.accept(w);
						counts.merge("rejected", 1, Integer::sum);
						errors.add(w.label() + ": " + e.getMessage());
					}
				}
			}
		}
	}

	private void apply(List<Write> batch, Map<String, Integer> counts, Done done) {
		Bundle b = new Bundle().setType(Bundle.BundleType.TRANSACTION);
		for (Write w : batch) {
			Bundle.BundleEntryComponent e = b.addEntry().setResource(w.resource());
			String type = w.resource().fhirType();
			if (w.isCreate()) {
				e.getRequest().setMethod(Bundle.HTTPVerb.POST).setUrl(type)
						.setIfNoneExist("identifier=" + w.system() + "|" + escape(w.value()));
			} else {
				String id = w.resource().getIdElement().getIdPart();
				w.resource().setId(type + "/" + id);
				e.getRequest().setMethod(Bundle.HTTPVerb.PUT).setUrl(type + "/" + id);
			}
		}
		Bundle response = systemDao.transaction(freshRequest(), b);
		for (int i = 0; i < batch.size(); i++) {
			Write w = batch.get(i);
			String location = response.getEntry().get(i).getResponse().getLocation();
			done.accept(w, new IdType(location).getIdPart());
			counts.merge(w.counter(), 1, Integer::sum);
		}
	}

	/** Token search value: commas, bars and backslashes are escaped. */
	static String escape(String value) {
		return value.replace("\\", "\\\\").replace(",", "\\,").replace("|", "\\|").replace("$", "\\$");
	}

	// ------------------------------------------------------------------ schedules (Endpoint per source)

	/** The Endpoint that keeps this source's schedule and last run; created on first use. */
	public Endpoint endpoint(EligibilityFeedProperties.Source source) {
		IFhirResourceDao<Endpoint> dao = daoRegistry.getResourceDao(Endpoint.class);
		SearchParameterMap map = SearchParameterMap.newSynchronous()
				.add(Endpoint.SP_IDENTIFIER, new TokenParam(ENDPOINT_SYSTEM, source.getName()));
		List<IBaseResource> found = dao.search(map, freshRequest()).getResources(0, 1);
		if (!found.isEmpty()) {
			return (Endpoint) found.get(0);
		}
		Endpoint e = new Endpoint();
		e.addIdentifier().setSystem(ENDPOINT_SYSTEM).setValue(source.getName());
		e.setStatus(Endpoint.EndpointStatus.ACTIVE);
		e.setName("Eligibility feed " + source.getName());
		e.setConnectionType(new Coding(RUN_TYPE_SYSTEM, "sql-eligibility-table", "SQL eligibility table"));
		e.addPayloadType().addCoding(new Coding(RUN_TYPE_SYSTEM, "eligibility-member-rows", "Eligibility member rows"));
		e.setAddress(ENDPOINT_SYSTEM + ":" + source.getName());
		try {
			e.setManagingOrganization(insurer(source.getInsurer()));
		} catch (Exception ex) {
			ourLog.warn("Eligibility feed {}: {}", source.getName(), ex.getMessage());
		}
		IdType id = (IdType) dao.create(e, freshRequest()).getId();
		e.setId(id.toUnqualifiedVersionless());
		return e;
	}

	/** Cron expression (6 fields, server time zone), or null for manual only. */
	public static String schedule(Endpoint e) {
		Extension x = e.getExtensionByUrl(EXT_SCHEDULE);
		return x == null || x.getValue() == null ? null : x.getValue().primitiveValue();
	}

	public static Date lastRun(Endpoint e) {
		Extension x = e.getExtensionByUrl(EXT_LAST_RUN);
		return x != null && x.getValue() instanceof InstantType t ? t.getValue() : null;
	}

	/** Next scheduled start, or null when the source is manual only. */
	public static Date nextRun(Endpoint e) {
		String cron = schedule(e);
		if (cron == null) {
			return null;
		}
		Date last = lastRun(e);
		Date from = last != null ? last : e.getMeta().getLastUpdated() != null ? e.getMeta().getLastUpdated() : new Date();
		ZonedDateTime next = CronExpression.parse(cron).next(from.toInstant().atZone(ZoneId.systemDefault()));
		return next == null ? null : Date.from(next.toInstant());
	}

	public void setSchedule(String sourceName, String cron) {
		EligibilityFeedProperties.Source source = sources.get(sourceName);
		if (source == null) {
			throw new IllegalArgumentException("Unknown eligibility feed: " + sourceName);
		}
		String value = cron == null || cron.isBlank() ? null : cron.trim();
		if (value != null && !CronExpression.isValidExpression(value)) {
			throw new IllegalArgumentException("Not a valid schedule: " + value);
		}
		Endpoint e = endpoint(source);
		e.getExtension().removeIf(x -> EXT_SCHEDULE.equals(x.getUrl()));
		if (value != null) {
			e.addExtension(EXT_SCHEDULE, new StringType(value));
		}
		update(e);
	}

	private void markLastRun(Endpoint e, Date when) {
		e.getExtension().removeIf(x -> EXT_LAST_RUN.equals(x.getUrl()));
		e.addExtension(EXT_LAST_RUN, new InstantType(when));
		update(e);
	}

	private void update(Endpoint e) {
		e.setId("Endpoint/" + e.getIdElement().getIdPart());
		daoRegistry.getResourceDao(Endpoint.class).update(e, freshRequest());
	}

	// ------------------------------------------------------------------ run history (AuditEvent)

	private void audit(RunResult r, Endpoint endpoint) {
		AuditEvent a = new AuditEvent();
		a.setType(new Coding(RUN_TYPE_SYSTEM, RUN_TYPE_CODE, "Eligibility feed run"));
		a.addSubtype(new Coding(RUN_TYPE_SYSTEM, r.trigger(), r.trigger()));
		a.setAction(AuditEvent.AuditEventAction.E);
		a.setPeriod(new Period().setStart(r.start()).setEnd(r.end()));
		a.setRecorded(r.end());
		a.setOutcome(switch (r.outcome()) {
			case "success" -> AuditEvent.AuditEventOutcome._0;
			case "warning" -> AuditEvent.AuditEventOutcome._4;
			default -> AuditEvent.AuditEventOutcome._8;
		});
		a.setOutcomeDesc(r.message());
		a.addAgent().setRequestor(true).setWho(new Reference().setDisplay(r.user()));
		a.getSource().setSite("eligibility-feed").setObserver(new Reference().setDisplay("FHIR server"));
		AuditEvent.AuditEventEntityComponent entity = a.addEntity().setName(r.source());
		if (endpoint != null && endpoint.getIdElement().hasIdPart()) {
			entity.setWhat(new Reference("Endpoint/" + endpoint.getIdElement().getIdPart()));
		}
		r.counts().forEach((k, v) -> entity.addDetail().setType(k).setValue(new StringType(String.valueOf(v))));
		r.errors().stream().limit(MAX_LISTED_ERRORS)
				.forEach(err -> entity.addDetail().setType("error").setValue(new StringType(err)));
		if (r.errors().size() > MAX_LISTED_ERRORS) {
			entity.addDetail().setType("error").setValue(new StringType(
					"... and " + (r.errors().size() - MAX_LISTED_ERRORS) + " more"));
		}
		daoRegistry.getResourceDao(AuditEvent.class).create(a, freshRequest());
	}

	/** The latest runs of all sources, newest first. */
	public List<AuditEvent> recentRuns(int count) {
		SearchParameterMap map = SearchParameterMap.newSynchronous()
				.add(AuditEvent.SP_TYPE, new TokenParam(RUN_TYPE_SYSTEM, RUN_TYPE_CODE));
		map.setSort(new SortSpec(AuditEvent.SP_DATE, SortOrderEnum.DESC));
		map.setCount(count);
		return daoRegistry.getResourceDao(AuditEvent.class).search(map, freshRequest()).getResources(0, count).stream()
				.map(AuditEvent.class::cast).toList();
	}

	/** A system request that never reuses cached search results (the feed must see its own last writes). */
	private static SystemRequestDetails freshRequest() {
		SystemRequestDetails rd = new SystemRequestDetails();
		rd.addHeader(Constants.HEADER_CACHE_CONTROL, Constants.CACHE_CONTROL_NO_CACHE);
		return rd;
	}

	private static String nvl(String s) {
		return s == null ? "(no member id)" : s;
	}
}
