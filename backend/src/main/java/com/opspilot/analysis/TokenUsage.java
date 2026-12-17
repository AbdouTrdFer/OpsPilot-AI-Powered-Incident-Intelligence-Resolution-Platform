package com.opspilot.analysis;

/** Model token consumption for one analysis; zero for deterministic generators. */
public record TokenUsage(long inputTokens, long outputTokens) {

	public static final TokenUsage NONE = new TokenUsage(0, 0);

}
