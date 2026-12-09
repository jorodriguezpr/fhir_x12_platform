// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.eligibilityfeed;

import org.hl7.fhir.r4.model.Endpoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.SmartLifecycle;

import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Starts scheduled syncs and runs manual ones. One worker thread runs every sync, so runs never overlap and a
 * manual "Run now" simply waits for a sync that is already going. The schedule check runs every
 * {@code scheduler-tick-seconds}.
 */
public class EligibilityFeedScheduler implements SmartLifecycle, DisposableBean {

	private static final Logger ourLog = LoggerFactory.getLogger(EligibilityFeedScheduler.class);

	private final EligibilityFeedService service;
	private final Set<String> queued = ConcurrentHashMap.newKeySet();
	private ScheduledExecutorService worker;
	private volatile boolean started;

	public EligibilityFeedScheduler(EligibilityFeedService service) {
		this.service = service;
	}

	@Override
	public synchronized void start() {
		worker = Executors.newSingleThreadScheduledExecutor(r -> {
			Thread t = new Thread(r, "eligibility-feed");
			t.setDaemon(true);
			return t;
		});
		EligibilityFeedProperties props = service.properties();
		if (props.isSchedulerEnabled()) {
			// sources managed on the portal can be added at any time, so the check runs even when there are none yet
			int tick = Math.max(10, props.getSchedulerTickSeconds());
			worker.scheduleWithFixedDelay(this::tick, tick, tick, TimeUnit.SECONDS);
			ourLog.info("Eligibility feed scheduler started ({} source(s) now)", service.sources().all().size());
		}
		started = true;
	}

	@Override
	public synchronized void stop() {
		started = false;
		if (worker != null) {
			worker.shutdownNow();
		}
	}

	@Override
	public void destroy() {
		stop();
	}

	@Override
	public boolean isRunning() {
		return started;
	}

	public boolean isQueued(String source) {
		return queued.contains(source);
	}

	/** Queues a manual run; returns false when one is already queued or running for this source. */
	public boolean runSoon(String source, String user) {
		if (service.isRunning(source) || !queued.add(source)) {
			return false;
		}
		worker.execute(() -> {
			queued.remove(source);
			runSafely(source, "manual", user);
		});
		return true;
	}

	/** Runs every source whose schedule says it is due. */
	void tick() {
		List<EligibilityFeedProperties.Source> sources;
		try {
			sources = service.sources().all();
		} catch (Exception e) {
			ourLog.error("Eligibility feed scheduler: the sources cannot be read: {}", e.getMessage());
			return;
		}
		for (EligibilityFeedProperties.Source s : sources) {
			if (!s.isEnabled() || !s.problems().isEmpty() || queued.contains(s.getName())) {
				continue;
			}
			try {
				Endpoint e = service.endpoint(s);
				Date next = EligibilityFeedService.nextRun(e);
				if (next != null && !next.after(new Date())) {
					runSafely(s.getName(), "scheduled", "scheduler");
				}
			} catch (Exception ex) {
				ourLog.error("Eligibility feed scheduler: {}", s.getName(), ex);
			}
		}
	}

	private void runSafely(String source, String trigger, String user) {
		try {
			service.run(source, trigger, user);
		} catch (Exception e) {
			ourLog.error("Eligibility feed {} could not start: {}", source, e.getMessage());
		}
	}
}
