package app.recovery.loop.api.metrics;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface HealthMetricSampleRepository extends JpaRepository<HealthMetricSample, UUID> {

	List<HealthMetricSample> findByTenantIdAndPatientProfileIdAndStartTimeBetween(
			UUID tenantId,
			UUID patientProfileId,
			Instant startTime,
			Instant endTime);

	List<HealthMetricSample> findByBatchId(UUID batchId);

	long countByBatchId(UUID batchId);

	void deleteByBatchId(UUID batchId);

	@Query("""
			select s.sampleHash
			from HealthMetricSample s
			where s.sampleHash in :sampleHashes
			""")
	List<String> findExistingSampleHashes(List<String> sampleHashes);

	@Query("""
			select s.metricType as metricType, count(s) as sampleCount
			from HealthMetricSample s
			where s.batchId = :batchId
			group by s.metricType
			order by count(s) desc
			""")
	List<MetricTypeCount> countByMetricTypeForBatch(UUID batchId);

	interface MetricTypeCount {

		String getMetricType();

		long getSampleCount();
	}
}
