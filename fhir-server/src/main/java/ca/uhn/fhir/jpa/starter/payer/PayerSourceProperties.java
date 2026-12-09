// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Connection to the payer database (the "Elegibility" SQL Server database) that
 * {@code $import-payer-data} reads from ({@code payer.source.*} in application.yaml).
 * The connection is opened only when an import runs, so the server starts without it.
 */
@ConfigurationProperties(prefix = "payer.source")
public class PayerSourceProperties {

	private String url;
	private String username;
	private String password;
	private String driverClassName = "com.microsoft.sqlserver.jdbc.SQLServerDriver";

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
		return password;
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

	public boolean isConfigured() {
		return url != null && !url.isBlank();
	}
}
