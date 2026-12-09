// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.platform;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Live view of the platform folder: settings.json and the decrypted secrets, re-read when the files change. For
 * settings that apply without a restart (eligibility feed sources). Without a folder (or before the first save on
 * the Settings page) {@link #active()} is false.
 */
public class PlatformFolder {

	private static final ObjectMapper JSON = new ObjectMapper();

	private final Path root;
	private JsonNode settings = MissingNode.getInstance();
	private long settingsStamp = -1;
	private JsonNode secrets = MissingNode.getInstance();
	private long secretsStamp = -1;
	private PlatformSecrets box;

	public PlatformFolder(String home) {
		this.root = home == null || home.isBlank() ? null : Path.of(home);
	}

	public Path root() {
		return root;
	}

	public boolean active() {
		return root != null && Files.isRegularFile(root.resolve("settings.json"));
	}

	/** settings.json, or a missing node. */
	public synchronized JsonNode settings() {
		if (!active()) {
			return MissingNode.getInstance();
		}
		Path f = root.resolve("settings.json");
		try {
			long stamp = Files.getLastModifiedTime(f).toMillis() ^ Files.size(f);
			if (stamp != settingsStamp) {
				settings = JSON.readTree(f.toFile());
				settingsStamp = stamp;
			}
			return settings;
		} catch (IOException e) {
			throw new IllegalStateException("The platform settings " + f + " cannot be read: " + e.getMessage(), e);
		}
	}

	/** A decrypted secret, or null when it is not set. */
	public synchronized String secret(String name) {
		if (root == null) {
			return null;
		}
		Path f = root.resolve("secrets.json");
		if (!Files.isRegularFile(f)) {
			return null;
		}
		try {
			long stamp = Files.getLastModifiedTime(f).toMillis() ^ Files.size(f);
			if (stamp != secretsStamp) {
				secrets = JSON.readTree(f.toFile());
				secretsStamp = stamp;
			}
			JsonNode sealed = secrets.path("values").path(name);
			if (sealed.isMissingNode()) {
				return null;
			}
			if (box == null) {
				box = PlatformSecrets.fromKeyFile(Files.readString(root.resolve("platform.key")));
			}
			return box.decrypt(name, sealed);
		} catch (IOException e) {
			throw new IllegalStateException("The platform secrets cannot be read: " + e.getMessage(), e);
		}
	}

	/** JDBC address for SQL Server from the connection fields the Settings page keeps. */
	public static String sqlServerUrl(JsonNode c) {
		String server = c.path("server").asText("localhost");
		int port = c.path("port").asInt(0);
		StringBuilder url = new StringBuilder("jdbc:sqlserver://").append(server);
		if (port > 0) {
			url.append(':').append(port);
		}
		url.append(";databaseName=").append(c.path("database").asText(""));
		url.append(";encrypt=").append(c.path("encrypt").asBoolean(true));
		url.append(";trustServerCertificate=").append(c.path("trustServerCertificate").asBoolean(false));
		return url.toString();
	}
}
