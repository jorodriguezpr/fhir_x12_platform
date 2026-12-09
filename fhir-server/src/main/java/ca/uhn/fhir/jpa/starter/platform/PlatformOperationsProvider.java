// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.platform;

import ca.uhn.fhir.rest.annotation.Operation;
import ca.uhn.fhir.rest.annotation.OperationParam;
import ca.uhn.fhir.rest.server.exceptions.InvalidRequestException;
import com.fasterxml.jackson.databind.JsonNode;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.Parameters;
import org.hl7.fhir.r4.model.StringType;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.Properties;

/**
 * {@code $platform-connection-test} (connection = fhirDatabase | payerDatabase), administrators only: tries the
 * database connection saved on Administration → Connections, before the server is restarted to use it.
 */
public class PlatformOperationsProvider {

	private static final Map<String, String> SECRETS = Map.of("fhirDatabase", "db.fhir.password", "payerDatabase", "db.payer.password");

	private final PlatformFolder folder;

	public PlatformOperationsProvider(PlatformFolder folder) {
		this.folder = folder;
	}

	@Operation(name = "$platform-connection-test", idempotent = false)
	public Parameters test(@OperationParam(name = "connection", min = 1, max = 1) StringType connection) {
		String which = connection == null ? null : connection.getValue();
		if (which == null || !SECRETS.containsKey(which)) {
			throw new InvalidRequestException("connection must be fhirDatabase or payerDatabase");
		}
		Parameters out = new Parameters();
		JsonNode c = folder.settings().path("connections").path(which);
		if (c.isMissingNode() || c.isNull()) {
			return result(out, false, "This connection is not managed on the portal");
		}
		String password;
		try {
			password = folder.secret(SECRETS.get(which));
		} catch (RuntimeException e) {
			return result(out, false, "The password cannot be read: " + e.getMessage());
		}
		if (password == null) {
			return result(out, false, "No password is set");
		}
		Properties p = new Properties();
		p.setProperty("user", c.path("username").asText(""));
		p.setProperty("password", password);
		DriverManager.setLoginTimeout(15);
		try (Connection conn = DriverManager.getConnection(PlatformFolder.sqlServerUrl(c), p);
				Statement st = conn.createStatement();
				ResultSet rs = st.executeQuery("SELECT DB_NAME()")) {
			rs.next();
			String db = rs.getString(1);
			out.addParameter("database", db);
			out.addParameter("server", conn.getMetaData().getDatabaseProductName() + " " + conn.getMetaData().getDatabaseProductVersion());
			return result(out, true, "Connected to " + db);
		} catch (SQLException e) {
			return result(out, false, "Cannot connect: " + e.getMessage());
		}
	}

	private static Parameters result(Parameters out, boolean ok, String message) {
		out.addParameter("ok", new BooleanType(ok));
		out.addParameter("message", new StringType(message));
		return out;
	}
}
