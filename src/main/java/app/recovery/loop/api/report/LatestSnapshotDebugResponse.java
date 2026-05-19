package app.recovery.loop.api.report;

import java.util.Map;

public record LatestSnapshotDebugResponse(
		Object payloadRecebido,
		Map<String, MetricDetection> metricasDetectadas,
		DailyHealthSnapshot snapshotNormalizado,
		UserReportPreferences preferenciasUsuario,
		String promptFinalEnviadoAoOpenClaw) {
}
