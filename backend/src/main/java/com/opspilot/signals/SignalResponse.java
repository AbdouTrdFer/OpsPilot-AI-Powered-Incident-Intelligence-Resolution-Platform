package com.opspilot.signals;

import java.util.UUID;

public record SignalResponse(UUID incidentId, String action) {
}
