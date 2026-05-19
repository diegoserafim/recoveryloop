package app.recovery.loop.api.checkin;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.recovery.loop.api.tenant.DefaultPatientContext;
import app.recovery.loop.api.tenant.DefaultPatientContextService;

@Service
class DailyCheckinService {

	private final DailyCheckinRepository dailyCheckinRepository;
	private final DefaultPatientContextService defaultPatientContextService;

	DailyCheckinService(
			DailyCheckinRepository dailyCheckinRepository,
			DefaultPatientContextService defaultPatientContextService) {
		this.dailyCheckinRepository = dailyCheckinRepository;
		this.defaultPatientContextService = defaultPatientContextService;
	}

	@Transactional
	DailyCheckinResponse create(DailyCheckinRequest request) {
		DefaultPatientContext context = defaultPatientContextService.resolve();
		DailyCheckin checkin = dailyCheckinRepository
				.findByTenantIdAndPatientProfileIdAndCheckinDate(
						context.tenant().getId(),
						context.patientProfile().getId(),
						request.checkinDate())
				.orElseGet(DailyCheckin::new);

		if (checkin.getId() == null) {
			checkin.setTenantId(context.tenant().getId());
			checkin.setPatientProfileId(context.patientProfile().getId());
			checkin.setCheckinDate(request.checkinDate());
		}

		checkin.setPainLevel(request.painLevel());
		checkin.setFatigueLevel(request.fatigueLevel());
		checkin.setBowelStatus(request.bowelStatus());
		checkin.setUrineNightEvents(request.urineNightEvents());
		checkin.setParesthesiaLevel(request.paresthesiaLevel());
		checkin.setMood(request.mood());
		checkin.setNotes(request.notes());

		return DailyCheckinResponse.from(dailyCheckinRepository.save(checkin));
	}

	@Transactional(readOnly = true)
	Optional<DailyCheckinResponse> latest() {
		DefaultPatientContext context = defaultPatientContextService.resolve();
		return dailyCheckinRepository
				.findTopByTenantIdAndPatientProfileIdOrderByCheckinDateDescCreatedAtDesc(
						context.tenant().getId(),
						context.patientProfile().getId())
				.map(DailyCheckinResponse::from);
	}
}
