// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.DomainResource;
import org.hl7.fhir.r4.model.IdType;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ca.uhn.fhir.jpa.api.dao.DaoRegistry;
import ca.uhn.fhir.jpa.api.dao.IFhirResourceDao;
import ca.uhn.fhir.jpa.api.dao.IFhirSystemDao;
import ca.uhn.fhir.rest.api.server.RequestDetails;
import ca.uhn.fhir.rest.api.server.SystemRequestDetails;
import ca.uhn.fhir.rest.server.exceptions.InternalErrorException;
import ca.uhn.fhir.rest.server.exceptions.ResourceGoneException;
import ca.uhn.fhir.rest.server.exceptions.ResourceNotFoundException;

/**
 * Loads the payer database into the FHIR store.
 *
 * <p>Every record becomes a conditional create ({@code POST Patient} with
 * {@code If-None-Exist: identifier=urn:payerdb:patient|1051}) in one FHIR transaction, so the import can run again
 * at any time: new records are created, records already in the FHIR store are left exactly as they are (people
 * maintain them in the portal from then on), nothing is duplicated. Records that already existed in the FHIR
 * store before the payer database was built (the {@code hapi_resource_id} column) first get the payer
 * identifier, so they are recognised instead of copied.
 */
public class PayerImportService {

	private static final Logger ourLog = LoggerFactory.getLogger(PayerImportService.class);

	private final PayerSourceProperties source;
	private final DaoRegistry daoRegistry;
	private final IFhirSystemDao<Bundle, ?> systemDao;

	public PayerImportService(PayerSourceProperties source, DaoRegistry daoRegistry, IFhirSystemDao<Bundle, ?> systemDao) {
		this.source = source;
		this.daoRegistry = daoRegistry;
		this.systemDao = systemDao;
	}

	/** Counts per resource type, plus the transaction result. */
	public record Result(Map<String, Integer> counts, Bundle transactionResponse) {}

	public Result importAll() {
		if (!source.isConfigured()) {
			throw new InternalErrorException("payer.source.url is not configured");
		}
		Bundle bundle;
		Map<String, List<String[]>> existing;
		try (Connection conn = connect()) {
			existing = existingFhirIds(conn);
			bundle = buildTransaction(conn);
		} catch (SQLException e) {
			ourLog.error("Reading the payer database failed", e);
			throw new InternalErrorException("Reading the payer database failed: " + e.getMessage(), e);
		}
		RequestDetails system = new SystemRequestDetails();
		linkExisting(existing, system);
		Map<String, Integer> counts = new LinkedHashMap<>();
		for (Bundle.BundleEntryComponent e : bundle.getEntry()) {
			counts.merge(e.getResource().fhirType(), 1, Integer::sum);
		}
		ourLog.info("Importing payer data: {}", counts);
		Bundle response = systemDao.transaction(system, bundle);
		return new Result(counts, response);
	}

	private Connection connect() throws SQLException {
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
		return DriverManager.getConnection(source.getUrl(), p);
	}

	/** Builds the transaction bundle from the payer database. Package-private for tests. */
	Bundle buildTransaction(Connection conn) throws SQLException {
		Bundle b = new Bundle().setType(Bundle.BundleType.TRANSACTION);

		for (Row r : rows(conn, "SELECT * FROM organization_payor ORDER BY payor_id")) {
			add(b, PayerRowMapper.organization(r));
		}
		for (Row r : rows(conn, "SELECT * FROM practitioner_resource ORDER BY practitioner_id")) {
			add(b, PayerRowMapper.practitioner(r));
		}
		for (Row r : rows(conn, "SELECT * FROM patient_resource ORDER BY patient_id")) {
			add(b, PayerRowMapper.patient(r));
		}

		Map<String, List<Row>> costs = group(rows(conn, "SELECT * FROM coverage_cost_to_beneficiary ORDER BY cost_id"), "coverage_id");
		for (Row r : rows(conn, "SELECT c.*, CASE WHEN EXISTS (SELECT 1 FROM patient_resource p WHERE p.patient_id = c.policy_holder_id)"
				+ " THEN 1 ELSE 0 END AS holder_is_patient FROM coverage c ORDER BY c.coverage_id")) {
			add(b, PayerRowMapper.coverage(r, costs.getOrDefault(r.str("coverage_id"), List.of()),
					Boolean.TRUE.equals(r.bool("holder_is_patient"))));
		}

		Map<String, List<Row>> reqItems = group(rows(conn, "SELECT * FROM coverage_eligibility_request_item ORDER BY item_id"), "eligibility_request_id");
		for (Row r : rows(conn, "SELECT * FROM coverage_eligibility_request ORDER BY eligibility_request_id")) {
			add(b, PayerRowMapper.eligibilityRequest(r, reqItems.getOrDefault(r.str("eligibility_request_id"), List.of())));
		}
		Map<String, List<Row>> benefits = group(rows(conn, "SELECT * FROM coverage_eligibility_response_benefit ORDER BY benefit_id"), "response_id");
		for (Row r : rows(conn, "SELECT s.*, q.purpose AS request_purpose FROM coverage_eligibility_response s"
				+ " LEFT JOIN coverage_eligibility_request q ON q.eligibility_request_id = s.request_id ORDER BY s.response_id")) {
			add(b, PayerRowMapper.eligibilityResponse(r, r.str("request_purpose"), benefits.getOrDefault(r.str("response_id"), List.of())));
		}

		// claim_item.item_sequence numbers items across the whole table: position within the claim instead
		List<Row> claimItems = rows(conn, "SELECT * FROM claim_item ORDER BY claim_id, item_sequence");
		Map<String, List<Row>> itemsByClaim = group(claimItems, "claim_id");
		Map<Integer, Integer> itemPosition = new HashMap<>();
		itemsByClaim.values().forEach(list -> {
			for (int i = 0; i < list.size(); i++) {
				itemPosition.put(list.get(i).integer("item_sequence"), i + 1);
			}
		});
		for (Row r : rows(conn, "SELECT c.*, CASE WHEN EXISTS (SELECT 1 FROM practitioner_resource p WHERE p.practitioner_id = c.provider_id)"
				+ " THEN 'Practitioner' ELSE 'Organization' END AS provider_type FROM claim c ORDER BY c.claim_id")) {
			add(b, PayerRowMapper.claim(r, r.str("provider_type"), itemsByClaim.getOrDefault(r.str("claim_id"), List.of())));
		}
		Map<String, List<Row>> adj = group(rows(conn, "SELECT * FROM claim_response_item_adjudication ORDER BY item_sequence, adj_id"), "response_id");
		Map<String, List<Row>> totals = group(rows(conn, "SELECT * FROM claim_response_total ORDER BY total_id"), "response_id");
		Map<String, List<Row>> notes = group(rows(conn, "SELECT * FROM claim_response_process_note ORDER BY note_sequence, note_id"), "response_id");
		Map<String, List<Row>> errors = group(rows(conn, "SELECT * FROM claim_response_error ORDER BY error_id"), "response_id");
		for (Row r : rows(conn, "SELECT * FROM claim_response ORDER BY response_id")) {
			String id = r.str("response_id");
			add(b, PayerRowMapper.claimResponse(r, adj.getOrDefault(id, List.of()), totals.getOrDefault(id, List.of()),
					notes.getOrDefault(id, List.of()), errors.getOrDefault(id, List.of()), itemPosition));
		}

		for (Row r : rows(conn, "SELECT * FROM observation_resource ORDER BY observation_id")) {
			add(b, PayerRowMapper.observation(r));
		}
		return b;
	}

	private static void add(Bundle b, DomainResource resource) {
		Identifier id = payerIdentifier(resource);
		b.addEntry().setResource(resource).getRequest()
				.setMethod(Bundle.HTTPVerb.POST)
				.setUrl(resource.fhirType())
				.setIfNoneExist("identifier=" + id.getSystem() + "|" + id.getValue());
	}

	private static Identifier payerIdentifier(Resource resource) {
		for (org.hl7.fhir.r4.model.Base b : resource.getNamedProperty("identifier").getValues()) {
			Identifier i = (Identifier) b;
			if (i.getSystem() != null && i.getSystem().startsWith(PayerFhir.ID_BASE)) {
				return i;
			}
		}
		throw new IllegalStateException(resource.fhirType() + " has no payer identifier");
	}

	/** Rows that say which FHIR resource they came from: [resource type, FHIR id, payer kind, payer id]. */
	private Map<String, List<String[]>> existingFhirIds(Connection conn) throws SQLException {
		Map<String, List<String[]>> out = new LinkedHashMap<>();
		String[][] tables = {
			{"Patient", "patient_resource", "patient_id", "patient"},
			{"Practitioner", "practitioner_resource", "practitioner_id", "practitioner"},
			{"Organization", "organization_payor", "payor_id", "organization"},
			{"Observation", "observation_resource", "observation_id", "observation"}
		};
		for (String[] t : tables) {
			for (Row r : rows(conn, "SELECT " + t[2] + " AS pid, hapi_resource_id FROM " + t[1] + " WHERE hapi_resource_id IS NOT NULL")) {
				out.computeIfAbsent(t[0], k -> new ArrayList<>()).add(new String[] {r.str("hapi_resource_id"), t[3], r.str("pid")});
			}
		}
		return out;
	}

	/** Gives resources that already exist in the FHIR store their payer identifier, so the import updates them. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	private void linkExisting(Map<String, List<String[]>> existing, RequestDetails system) {
		existing.forEach((type, list) -> {
			IFhirResourceDao dao = daoRegistry.getResourceDao(type);
			for (String[] e : list) {
				IBaseResource res;
				try {
					res = dao.read(new IdType(type, e[0]), system);
				} catch (ResourceNotFoundException | ResourceGoneException notThere) {
					continue;
				}
				DomainResource r = (DomainResource) res;
				String system0 = PayerFhir.ID_BASE + e[1];
				boolean has = r.getNamedProperty("identifier").getValues().stream()
						.map(Identifier.class::cast)
						.anyMatch(i -> system0.equals(i.getSystem()) && e[2].equals(i.getValue()));
				if (!has) {
					r.setProperty("identifier", PayerFhir.identifier(e[1], e[2]));
					dao.update(r, system);
					ourLog.info("Linked existing {}/{} to payer record {}", type, e[0], e[2]);
				}
			}
		});
	}

	private static List<Row> rows(Connection conn, String sql) throws SQLException {
		List<Row> out = new ArrayList<>();
		try (PreparedStatement st = conn.prepareStatement(sql); ResultSet rs = st.executeQuery()) {
			while (rs.next()) {
				out.add(Row.read(rs));
			}
		}
		return out;
	}

	private static Map<String, List<Row>> group(List<Row> rows, String column) {
		Map<String, List<Row>> out = new LinkedHashMap<>();
		for (Row r : rows) {
			out.computeIfAbsent(r.str(column), k -> new ArrayList<>()).add(r);
		}
		return out;
	}
}
