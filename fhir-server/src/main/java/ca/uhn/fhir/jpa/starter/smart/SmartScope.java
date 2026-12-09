// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.smart;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One SMART on FHIR resource scope, for example {@code user/Claim.read} (SMART v1) or
 * {@code patient/Coverage.rs} (SMART v2).
 *
 * <p>v1 permissions: {@code read}, {@code write}, {@code *}. v2 permissions: any of the letters
 * {@code c r u d s} (create, read, update, delete, search) in that order.
 */
public record SmartScope(Context context, String resourceType, boolean create, boolean read, boolean update,
		boolean delete, boolean search) {

	/** Whose data the scope covers. */
	public enum Context {
		/** Only the patient named in the token's {@code patient} claim. */
		PATIENT,
		/** Whatever the signed-in user may see. */
		USER,
		/** A backend system acting on its own behalf (client credentials). */
		SYSTEM
	}

	private static final Pattern SCOPE = Pattern.compile("^(patient|user|system)/([A-Za-z]+|\\*)\\.([a-z*]+)(\\?.*)?$");

	/** Parses one scope; returns empty for scopes that are not resource scopes ({@code openid}, {@code launch}, ...). */
	public static Optional<SmartScope> parse(String scope) {
		if (scope == null) {
			return Optional.empty();
		}
		Matcher m = SCOPE.matcher(scope.trim());
		if (!m.matches()) {
			return Optional.empty();
		}
		Context context = Context.valueOf(m.group(1).toUpperCase(Locale.ROOT));
		String type = m.group(2);
		String perm = m.group(3);
		switch (perm) {
			case "read":
				return Optional.of(new SmartScope(context, type, false, true, false, false, true));
			case "write":
				return Optional.of(new SmartScope(context, type, true, false, true, true, false));
			case "*":
				return Optional.of(new SmartScope(context, type, true, true, true, true, true));
			default:
				if (!perm.matches("c?r?u?d?s?") || perm.isEmpty()) {
					return Optional.empty();
				}
				return Optional.of(new SmartScope(context, type, perm.contains("c"), perm.contains("r"),
						perm.contains("u"), perm.contains("d"), perm.contains("s")));
		}
	}

	/** Parses a space-separated scope string (the {@code scope} claim) or a list of scopes. */
	public static List<SmartScope> parseAll(Collection<String> scopes) {
		List<SmartScope> out = new ArrayList<>();
		for (String s : scopes) {
			for (String part : s.split("\\s+")) {
				parse(part).ifPresent(out::add);
			}
		}
		return out;
	}

	public boolean allTypes() {
		return "*".equals(resourceType);
	}

	public boolean canWrite() {
		return create || update || delete;
	}
}
