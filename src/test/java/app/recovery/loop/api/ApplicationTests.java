package app.recovery.loop.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.test.web.servlet.MockMvc;

import app.recovery.loop.api.ai.AiRunLogRepository;
import app.recovery.loop.api.checkin.DailyCheckinRepository;
import app.recovery.loop.api.ingestion.HealthDataBatchRepository;
import app.recovery.loop.api.ingestion.HealthRawPayloadRepository;
import app.recovery.loop.api.metrics.HealthMetricSampleRepository;
import app.recovery.loop.api.notification.NotificationChannelRepository;
import app.recovery.loop.api.patient.PatientProfileRepository;
import app.recovery.loop.api.report.DailyReportRepository;
import app.recovery.loop.api.report.ReportPromptTemplateRepository;
import app.recovery.loop.api.report.UserReportPreferencesRepository;
import app.recovery.loop.api.tenant.TenantRepository;

import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
				+ "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration,"
				+ "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration"
})
@AutoConfigureMockMvc
class ApplicationTests {

	private final MockMvc mockMvc;

	@Autowired
	ApplicationTests(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@Test
	void contextLoads() {
	}

	@Test
	void pingReturnsApplicationStatus() throws Exception {
		mockMvc.perform(get("/api/v1/ping"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(jsonPath("$.appName").value("recoveryloop-api"))
				.andExpect(jsonPath("$.timestamp").exists());
	}

	@Test
	void actuatorHealthIsExposed() throws Exception {
		mockMvc.perform(get("/actuator/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"));
	}

	@TestConfiguration
	static class RepositoryMocksConfig {

		@Bean
		HealthDataBatchRepository healthDataBatchRepository() {
			return mock(HealthDataBatchRepository.class);
		}

		@Bean
		HealthRawPayloadRepository healthRawPayloadRepository() {
			return mock(HealthRawPayloadRepository.class);
		}

		@Bean
		HealthMetricSampleRepository healthMetricSampleRepository() {
			return mock(HealthMetricSampleRepository.class);
		}

		@Bean
		TenantRepository tenantRepository() {
			return mock(TenantRepository.class);
		}

		@Bean
		PatientProfileRepository patientProfileRepository() {
			return mock(PatientProfileRepository.class);
		}

		@Bean
		DailyCheckinRepository dailyCheckinRepository() {
			return mock(DailyCheckinRepository.class);
		}

		@Bean
		DailyReportRepository dailyReportRepository() {
			return mock(DailyReportRepository.class);
		}

		@Bean
		UserReportPreferencesRepository userReportPreferencesRepository() {
			return mock(UserReportPreferencesRepository.class);
		}

		@Bean
		ReportPromptTemplateRepository reportPromptTemplateRepository() {
			return mock(ReportPromptTemplateRepository.class);
		}

		@Bean
		AiRunLogRepository aiRunLogRepository() {
			return mock(AiRunLogRepository.class);
		}

		@Bean
		NotificationChannelRepository notificationChannelRepository() {
			return mock(NotificationChannelRepository.class);
		}
	}

}
