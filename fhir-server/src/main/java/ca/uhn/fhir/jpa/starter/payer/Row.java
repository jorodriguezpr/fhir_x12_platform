// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** One database row, by lower-case column name. Keeps the mapping code independent of JDBC (and testable). */
public final class Row {

	private final Map<String, Object> values;

	public Row(Map<String, Object> values) {
		this.values = new LinkedHashMap<>();
		values.forEach((k, v) -> this.values.put(k.toLowerCase(Locale.ROOT), v));
	}

	public static Row of(Object... keyValues) {
		Map<String, Object> m = new LinkedHashMap<>();
		for (int i = 0; i + 1 < keyValues.length; i += 2) {
			m.put(String.valueOf(keyValues[i]), keyValues[i + 1]);
		}
		return new Row(m);
	}

	static Row read(ResultSet rs) throws SQLException {
		ResultSetMetaData md = rs.getMetaData();
		Map<String, Object> m = new LinkedHashMap<>();
		for (int i = 1; i <= md.getColumnCount(); i++) {
			m.put(md.getColumnLabel(i), rs.getObject(i));
		}
		return new Row(m);
	}

	/** Text value, or null when missing or blank. */
	public String str(String column) {
		Object v = values.get(column);
		if (v == null) {
			return null;
		}
		String s = String.valueOf(v).trim();
		return s.isEmpty() ? null : s;
	}

	public BigDecimal dec(String column) {
		Object v = values.get(column);
		if (v == null) {
			return null;
		}
		if (v instanceof BigDecimal b) {
			return b;
		}
		if (v instanceof Number n) {
			return new BigDecimal(n.toString());
		}
		try {
			return new BigDecimal(String.valueOf(v).trim());
		} catch (NumberFormatException e) {
			return null;
		}
	}

	public Integer integer(String column) {
		BigDecimal d = dec(column);
		return d == null ? null : d.intValue();
	}

	/** True/false for BIT columns; null when missing. */
	public Boolean bool(String column) {
		Object v = values.get(column);
		if (v == null) {
			return null;
		}
		if (v instanceof Boolean b) {
			return b;
		}
		if (v instanceof Number n) {
			return n.intValue() != 0;
		}
		String s = String.valueOf(v).trim().toLowerCase(Locale.ROOT);
		return s.equals("1") || s.equals("true") || s.equals("yes");
	}

	/** DATE / DATETIME columns as java.util.Date; null when missing. */
	public Date date(String column) {
		Object v = values.get(column);
		if (v instanceof java.sql.Date d) {
			return new Date(d.getTime());
		}
		if (v instanceof java.sql.Timestamp t) {
			return new Date(t.getTime());
		}
		if (v instanceof Date d) {
			return d;
		}
		if (v instanceof java.time.LocalDate ld) {
			return java.sql.Date.valueOf(ld);
		}
		if (v instanceof java.time.LocalDateTime ldt) {
			return java.sql.Timestamp.valueOf(ldt);
		}
		return null;
	}

	public boolean has(String column) {
		return str(column) != null;
	}

	@Override
	public String toString() {
		return values.toString();
	}
}
