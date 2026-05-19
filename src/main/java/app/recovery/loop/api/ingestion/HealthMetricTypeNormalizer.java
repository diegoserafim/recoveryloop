package app.recovery.loop.api.ingestion;

import java.util.Locale;

public final class HealthMetricTypeNormalizer {

	private HealthMetricTypeNormalizer() {
	}

	public static String canonicalMetricType(String metricName) {
		if (metricName == null || metricName.isBlank()) {
			return "unknown";
		}
		String normalized = metricName.toLowerCase(Locale.ROOT)
				.replace("hkquantitytypeidentifier", "")
				.replace("hkcategorytypeidentifier", "")
				.replace("apple", "")
				.replaceAll("[^a-z0-9]+", "_");
		if (normalized.contains("sleep")) {
			return "sleep_analysis";
		}
		if (normalized.contains("heart_rate_variability") || normalized.contains("hrv") || normalized.contains("sdnn")) {
			return "heart_rate_variability_sdnn";
		}
		if (normalized.contains("resting") && normalized.contains("heart")) {
			return "resting_heart_rate";
		}
		if (normalized.contains("heart_rate") || normalized.equals("heartrate") || normalized.contains("heart")) {
			return "heart_rate";
		}
		if (normalized.contains("step")) {
			return "steps";
		}
		if (normalized.contains("active_energy") || normalized.contains("active_calorie")) {
			return "active_energy";
		}
		if (normalized.contains("dietary_water") || normalized.contains("urine") || normalized.contains("void")) {
			return "urine_events";
		}
		if (normalized.contains("mindful_session") || normalized.contains("catheter")) {
			return "catheterization_events";
		}
		if (normalized.contains("exercise") || normalized.contains("workout")) {
			return "exercise";
		}
		if (normalized.contains("walking_running") || normalized.contains("walk_run") || normalized.contains("distance")) {
			return "walking_running_distance";
		}
		if (normalized.contains("respiratory")) {
			return "respiratory_rate";
		}
		if (normalized.contains("oxygen") || normalized.contains("spo2") || normalized.contains("o2")) {
			return "blood_oxygen";
		}
		return normalized.length() > 80 ? normalized.substring(0, 80) : normalized;
	}
}
