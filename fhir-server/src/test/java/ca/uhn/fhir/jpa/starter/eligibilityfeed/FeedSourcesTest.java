// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.eligibilityfeed;

import ca.uhn.fhir.jpa.starter.platform.PlatformFolder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Sources managed on the portal (platform settings) replace the configured ones and are read live. */
class FeedSourcesTest {

	private static String seal(byte[] key, String name, String value) throws Exception {
		byte[] iv = new byte[12];
		new SecureRandom().nextBytes(iv);
		Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
		c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
		c.updateAAD(name.getBytes(StandardCharsets.UTF_8));
		byte[] data = c.doFinal(value.getBytes(StandardCharsets.UTF_8));
		return "{\"v\":1,\"iv\":\"" + Base64.getEncoder().encodeToString(iv) + "\",\"data\":\""
				+ Base64.getEncoder().encodeToString(data) + "\"}";
	}

	@Test
	void portalSourcesReplaceConfiguredOnesAndApplyLive(@TempDir Path home) throws Exception {
		EligibilityFeedProperties props = new EligibilityFeedProperties();
		EligibilityFeedProperties.Source configured = new EligibilityFeedProperties.Source();
		configured.setName("from-config");
		props.setSources(List.of(configured));

		FeedSources sources = new FeedSources(props, new PlatformFolder(home.toString()));
		assertFalse(sources.managedOnPortal());
		assertEquals("from-config", sources.all().get(0).getName());

		byte[] key = new byte[32];
		new SecureRandom().nextBytes(key);
		Files.writeString(home.resolve("platform.key"), Base64.getEncoder().encodeToString(key));
		Files.writeString(home.resolve("secrets.json"),
				"{\"revision\":1,\"values\":{\"feed.bayshore.password\":" + seal(key, "feed.bayshore.password", "Feed-Pw1") + "}}");
		Path settings = home.resolve("settings.json");
		Files.writeString(settings, """
				{"revision": 2, "eligibilityFeeds": [{"name": "bayshore", "insurer": "urn:payer|BHP",
				  "server": "dbhost\\\\SQL2022", "database": "EligibilityImportFeed", "encrypt": true,
				  "trustServerCertificate": false, "username": "reader", "table": "dbo.eligibility_member",
				  "maxEndPercent": 15, "enabled": true}]}""");

		assertTrue(sources.managedOnPortal());
		EligibilityFeedProperties.Source s = sources.get("bayshore");
		assertNull(sources.get("from-config"), "the configured sources no longer count");
		assertEquals("jdbc:sqlserver://dbhost\\SQL2022;databaseName=EligibilityImportFeed;encrypt=true;trustServerCertificate=false", s.getUrl());
		assertEquals("Feed-Pw1", s.getPassword());
		assertEquals(15, s.getMaxEndPercent());
		assertTrue(s.isEnabled());
		assertTrue(s.problems().isEmpty(), s.problems().toString());

		// a change on the portal applies at the next use
		Files.writeString(settings, """
				{"revision": 3, "eligibilityFeeds": [{"name": "bayshore", "insurer": "urn:payer|BHP", "server": "dbhost",
				  "port": 1433, "database": "EligibilityImportFeed", "enabled": false}]}""");
		Files.setLastModifiedTime(settings, FileTime.fromMillis(System.currentTimeMillis() + 5000));
		EligibilityFeedProperties.Source changed = sources.get("bayshore");
		assertFalse(changed.isEnabled());
		assertTrue(changed.getUrl().startsWith("jdbc:sqlserver://dbhost:1433;"));
	}
}
