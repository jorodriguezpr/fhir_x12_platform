// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.eligibilityfeed;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Eligibility feeds ({@code eligibility-feed.*}, normally in config/secrets.yaml): one source per insurance company,
 * each an eligibility table in that company's own SQL Server database. Connection details stay in the
 * configuration; schedules are set in the portal and stored in the FHIR store.
 */
@ConfigurationProperties(prefix = "eligibility-feed")
public class EligibilityFeedProperties {

	/** Runs scheduled syncs. Manual runs work either way. */
	private boolean schedulerEnabled = true;

	/** How often the scheduler checks whether a source is due, in seconds. */
	private int schedulerTickSeconds = 60;

	private List<Source> sources = new ArrayList<>();

	public boolean isSchedulerEnabled() {
		return schedulerEnabled;
	}

	public void setSchedulerEnabled(boolean schedulerEnabled) {
		this.schedulerEnabled = schedulerEnabled;
	}

	public int getSchedulerTickSeconds() {
		return schedulerTickSeconds;
	}

	public void setSchedulerTickSeconds(int schedulerTickSeconds) {
		this.schedulerTickSeconds = schedulerTickSeconds;
	}

	public List<Source> getSources() {
		return sources;
	}

	public void setSources(List<Source> sources) {
		this.sources = sources;
	}

	public Source source(String name) {
		return sources.stream().filter(s -> s.getName() != null && s.getName().equals(name)).findFirst().orElse(null);
	}

	public static class Source {
		/** Short name: lower-case letters, digits and hyphens (part of identifier systems, so never change it). */
		private String name;
		/** The insurance company: {@code Organization/<id>} or an identifier {@code system|value}. */
		private String insurer;
		private String url;
		private String username;
		private String password;
		private String driverClassName = "com.microsoft.sqlserver.jdbc.SQLServerDriver";
		/** Table or view with one row per member and plan. */
		private String table = "dbo.eligibility_member";
		/**
		 * Safety limit: when a full sync would end more than this percentage of the source's active coverages
		 * (for example because the table was emptied by a failed load), nothing is ended and the run is a warning.
		 */
		private int maxEndPercent = 20;

		/** A disabled source is listed but not run (manually or on schedule). */
		private boolean enabled = true;

		/** The password from the platform secrets, read at each use (sources managed on the portal). */
		private java.util.function.Supplier<String> passwordSupplier;

		public String getName() {
			return name;
		}

		public void setName(String name) {
			this.name = name;
		}

		public String getInsurer() {
			return insurer;
		}

		public void setInsurer(String insurer) {
			this.insurer = insurer;
		}

		public String getUrl() {
			return url;
		}

		public void setUrl(String url) {
			this.url = url;
		}

		public String getUsername() {
			return username;
		}

		public void setUsername(String username) {
			this.username = username;
		}

		public String getPassword() {
			return passwordSupplier != null ? passwordSupplier.get() : password;
		}

		public void setPasswordSupplier(java.util.function.Supplier<String> passwordSupplier) {
			this.passwordSupplier = passwordSupplier;
		}

		public boolean isEnabled() {
			return enabled;
		}

		public void setEnabled(boolean enabled) {
			this.enabled = enabled;
		}

		public void setPassword(String password) {
			this.password = password;
		}

		public String getDriverClassName() {
			return driverClassName;
		}

		public void setDriverClassName(String driverClassName) {
			this.driverClassName = driverClassName;
		}

		public String getTable() {
			return table;
		}

		public void setTable(String table) {
			this.table = table;
		}

		public int getMaxEndPercent() {
			return maxEndPercent;
		}

		public void setMaxEndPercent(int maxEndPercent) {
			this.maxEndPercent = maxEndPercent;
		}

		/** Problems with this source's settings; empty when it can run. */
		public List<String> problems() {
			List<String> p = new ArrayList<>();
			if (name == null || !name.matches("[a-z0-9][a-z0-9-]{0,39}")) {
				p.add("name must be 1-40 lower-case letters, digits or hyphens");
			}
			if (insurer == null || insurer.isBlank()) {
				p.add("insurer is required (Organization/<id> or system|value)");
			}
			if (url == null || url.isBlank()) {
				p.add("url is required");
			}
			if (table == null || !table.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+){0,2}")) {
				p.add("table must be a plain table or view name, optionally schema-qualified");
			}
			if (maxEndPercent < 0 || maxEndPercent > 100) {
				p.add("max-end-percent must be 0-100");
			}
			return p;
		}
	}
}
