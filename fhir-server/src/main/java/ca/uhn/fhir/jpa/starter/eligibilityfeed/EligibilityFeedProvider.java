// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.eligibilityfeed;

import ca.uhn.fhir.jpa.starter.smart.SmartAuthorizationInterceptor;
import ca.uhn.fhir.jpa.starter.smart.SmartTokenValidator.SmartPrincipal;
import ca.uhn.fhir.rest.annotation.Operation;
import ca.uhn.fhir.rest.annotation.OperationParam;
import ca.uhn.fhir.rest.api.server.RequestDetails;
import ca.uhn.fhir.rest.server.exceptions.InvalidRequestException;
import ca.uhn.fhir.rest.server.exceptions.PreconditionFailedException;
import ca.uhn.fhir.rest.server.exceptions.ResourceNotFoundException;
import org.hl7.fhir.r4.model.AuditEvent;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.DateTimeType;
import org.hl7.fhir.r4.model.Endpoint;
import org.hl7.fhir.r4.model.IntegerType;
import org.hl7.fhir.r4.model.Parameters;
import org.hl7.fhir.r4.model.StringType;
import org.hl7.fhir.r4.model.Type;

import java.util.Date;

/**
 * Server operations for the eligibility feeds (administrators only; the SMART rules allow server operations to the
 * admin role alone):
 * <ul>
 *   <li>{@code $eligibility-feed-status}: the sources with their schedule, last and next run, and the latest runs</li>
 *   <li>{@code $eligibility-feed-run} (source, wait, requestedBy): starts a sync now; with wait=true runs it and returns the result</li>
 *   <li>{@code $eligibility-feed-test} (source): checks the connection, the table and the insurer without changing anything</li>
 *   <li>{@code $eligibility-feed-schedule} (source, schedule): sets a cron schedule, empty for manual only</li>
 * </ul>
 */
public class EligibilityFeedProvider {

	private final EligibilityFeedService service;
	private final EligibilityFeedScheduler scheduler;

	public EligibilityFeedProvider(EligibilityFeedService service, EligibilityFeedScheduler scheduler) {
		this.service = service;
		this.scheduler = scheduler;
	}

	@Operation(name = "$eligibility-feed-status", idempotent = true)
	public Parameters status(@OperationParam(name = "runs", max = 1) IntegerType runs) {
		Parameters out = new Parameters();
		out.addParameter("managedOnPortal", new BooleanType(service.sources().managedOnPortal()));
		for (EligibilityFeedProperties.Source s : service.sources().all()) {
			Parameters.ParametersParameterComponent p = out.addParameter().setName("source");
			part(p, "name", new StringType(s.getName()));
			part(p, "enabled", new BooleanType(s.isEnabled()));
			part(p, "insurer", new StringType(s.getInsurer()));
			part(p, "table", new StringType(s.getTable()));
			if (s.getUrl() != null) {
				part(p, "url", new StringType(s.getUrl()));
			}
			if (s.getUsername() != null) {
				part(p, "username", new StringType(s.getUsername()));
			}
			part(p, "maxEndPercent", new IntegerType(s.getMaxEndPercent()));
			part(p, "running", new BooleanType(service.isRunning(s.getName())));
			part(p, "queued", new BooleanType(scheduler.isQueued(s.getName())));
			if (!s.problems().isEmpty()) {
				part(p, "problem", new StringType(String.join("; ", s.problems())));
				continue;
			}
			try {
				Endpoint e = service.endpoint(s);
				if (e.hasManagingOrganization()) {
					part(p, "insurerName", new StringType(e.getManagingOrganization().getDisplay()));
				}
				String cron = EligibilityFeedService.schedule(e);
				part(p, "schedule", new StringType(cron == null ? "" : cron));
				date(p, "lastRun", EligibilityFeedService.lastRun(e));
				date(p, "nextRun", EligibilityFeedService.nextRun(e));
			} catch (Exception ex) {
				part(p, "problem", new StringType(ex.getMessage()));
			}
		}
		int count = runs == null || runs.getValue() == null ? 20 : Math.min(100, Math.max(1, runs.getValue()));
		for (AuditEvent a : service.recentRuns(count)) {
			Parameters.ParametersParameterComponent p = out.addParameter().setName("run");
			part(p, "source", new StringType(a.getEntityFirstRep().getName()));
			part(p, "trigger", new StringType(a.getSubtypeFirstRep().getCode()));
			part(p, "user", new StringType(a.getAgentFirstRep().getWho().getDisplay()));
			date(p, "start", a.getPeriod().getStart());
			date(p, "end", a.getPeriod().getEnd());
			part(p, "outcome", new StringType(outcome(a)));
			part(p, "message", new StringType(a.getOutcomeDesc()));
			for (AuditEvent.AuditEventEntityDetailComponent d : a.getEntityFirstRep().getDetail()) {
				String v = d.getValue() == null ? "" : d.getValue().primitiveValue();
				if ("error".equals(d.getType())) {
					part(p, "error", new StringType(v));
				} else {
					try {
						part(p, d.getType(), new IntegerType(Integer.parseInt(v)));
					} catch (NumberFormatException e) {
						part(p, d.getType(), new StringType(v));
					}
				}
			}
		}
		return out;
	}

	@Operation(name = "$eligibility-feed-run", idempotent = false)
	public Parameters run(@OperationParam(name = "source", min = 1, max = 1) StringType source,
			@OperationParam(name = "wait", max = 1) BooleanType wait,
			@OperationParam(name = "requestedBy", max = 1) StringType requestedBy, RequestDetails request) {
		String name = required(source);
		if (!service.sources().get(name).isEnabled()) {
			throw new PreconditionFailedException("Eligibility feed " + name + " is disabled");
		}
		String user = requestedBy != null && requestedBy.getValue() != null && !requestedBy.getValue().isBlank()
				? requestedBy.getValue().trim() : user(request);
		Parameters out = new Parameters();
		if (wait != null && Boolean.TRUE.equals(wait.getValue())) {
			EligibilityFeedService.RunResult r;
			try {
				r = service.run(name, "manual", user);
			} catch (IllegalStateException e) {
				throw new PreconditionFailedException(e.getMessage());
			}
			out.addParameter("outcome", r.outcome());
			out.addParameter("message", r.message());
			r.counts().forEach((k, v) -> out.addParameter(k, new IntegerType(v)));
			r.errors().forEach(err -> out.addParameter("error", err));
			return out;
		}
		boolean started = scheduler.runSoon(name, user);
		out.addParameter("started", new BooleanType(started));
		out.addParameter("message", started ? "The sync has started" : "A sync of this source is already running or queued");
		return out;
	}

	@Operation(name = "$eligibility-feed-test", idempotent = false)
	public Parameters test(@OperationParam(name = "source", min = 1, max = 1) StringType source) {
		EligibilityFeedService.TestResult r = service.test(required(source));
		Parameters out = new Parameters();
		out.addParameter("ok", new BooleanType(r.ok()));
		out.addParameter("message", r.message());
		if (r.rows() != null) {
			out.addParameter("rows", new IntegerType(r.rows()));
		}
		if (r.insurer() != null) {
			out.addParameter("insurer", r.insurer());
		}
		return out;
	}

	@Operation(name = "$eligibility-feed-schedule", idempotent = false)
	public Parameters schedule(@OperationParam(name = "source", min = 1, max = 1) StringType source,
			@OperationParam(name = "schedule", max = 1) StringType schedule) {
		String name = required(source);
		try {
			service.setSchedule(name, schedule == null ? null : schedule.getValue());
		} catch (IllegalArgumentException e) {
			throw new InvalidRequestException(e.getMessage());
		}
		Parameters out = new Parameters();
		out.addParameter("schedule", schedule == null || schedule.getValue() == null ? "" : schedule.getValue().trim());
		return out;
	}

	private String required(StringType source) {
		String name = source == null ? null : source.getValue();
		if (name == null || service.sources().get(name) == null) {
			throw new ResourceNotFoundException("Unknown eligibility feed: " + name);
		}
		return name;
	}

	private static String user(RequestDetails request) {
		SmartPrincipal p = SmartAuthorizationInterceptor.principal(request);
		return p == null || p.subject() == null ? "administrator" : p.subject();
	}

	private static String outcome(AuditEvent a) {
		if (a.getOutcome() == null) {
			return "unknown";
		}
		return switch (a.getOutcome()) {
			case _0 -> "success";
			case _4 -> "warning";
			default -> "failed";
		};
	}

	private static void part(Parameters.ParametersParameterComponent p, String name, Type value) {
		p.addPart().setName(name).setValue(value);
	}

	private static void date(Parameters.ParametersParameterComponent p, String name, Date d) {
		if (d != null) {
			part(p, name, new DateTimeType(d));
		}
	}
}
