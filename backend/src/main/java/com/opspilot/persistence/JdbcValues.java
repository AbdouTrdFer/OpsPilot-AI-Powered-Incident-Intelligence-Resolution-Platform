package com.opspilot.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** Conversions between domain values and the column types used by the Flyway migrations. */
public final class JdbcValues {

	private JdbcValues() {
	}

	public static String text(UUID value) {
		return value == null ? null : value.toString();
	}

	public static String text(Enum<?> value) {
		return value == null ? null : value.name();
	}

	/** Timestamps are always written in UTC so the stored value does not depend on the server's zone. */
	public static OffsetDateTime timestamp(Instant value) {
		return value == null ? null : value.atOffset(ZoneOffset.UTC);
	}

	public static UUID uuid(ResultSet row, String column) throws SQLException {
		String value = row.getString(column);
		return value == null ? null : UUID.fromString(value);
	}

	public static Instant instant(ResultSet row, String column) throws SQLException {
		OffsetDateTime value = row.getObject(column, OffsetDateTime.class);
		return value == null ? null : value.toInstant();
	}

	public static <E extends Enum<E>> E enumValue(ResultSet row, String column, Class<E> type) throws SQLException {
		String value = row.getString(column);
		return value == null ? null : Enum.valueOf(type, value);
	}

}
