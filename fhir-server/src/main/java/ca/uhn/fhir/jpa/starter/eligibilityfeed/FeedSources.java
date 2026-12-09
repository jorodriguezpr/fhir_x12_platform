// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.eligibilityfeed;

import ca.uhn.fhir.jpa.starter.platform.PlatformFolder;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/**
 * The eligibility feed sources. When the platform settings have an {@code eligibilityFeeds} list (Administration →
 * Eligibility feeds), that list is used and read again at every use, so changes apply without a restart; the
 * password of a source is the secret {@code feed.<name>.password}. Otherwise the sources of
 * {@code eligibility-feed.sources} in the configuration files are used.
 */
public class FeedSources {

	private final EligibilityFeedProperties props;
	private final PlatformFolder folder;

	public FeedSources(EligibilityFeedProperties props, PlatformFolder folder) {
		this.props = props;
		this.folder = folder;
	}

	/** True when the sources come from the platform settings (managed on the portal). */
	public boolean managedOnPortal() {
		return folder != null && folder.active() && folder.settings().path("eligibilityFeeds").isArray();
	}

	public List<EligibilityFeedProperties.Source> all() {
		if (!managedOnPortal()) {
			return props.getSources();
		}
		List<EligibilityFeedProperties.Source> out = new ArrayList<>();
		for (JsonNode f : folder.settings().path("eligibilityFeeds")) {
			EligibilityFeedProperties.Source s = new EligibilityFeedProperties.Source();
			s.setName(f.path("name").asText(null));
			s.setInsurer(f.path("insurer").asText(null));
			s.setUrl(PlatformFolder.sqlServerUrl(f));
			s.setUsername(f.path("username").asText(null));
			s.setTable(f.path("table").asText("dbo.eligibility_member"));
			s.setMaxEndPercent(f.path("maxEndPercent").asInt(20));
			s.setEnabled(f.path("enabled").asBoolean(true));
			s.setPasswordSupplier(() -> folder.secret("feed." + s.getName() + ".password"));
			out.add(s);
		}
		return out;
	}

	public EligibilityFeedProperties.Source get(String name) {
		return all().stream().filter(s -> s.getName() != null && s.getName().equals(name)).findFirst().orElse(null);
	}
}
