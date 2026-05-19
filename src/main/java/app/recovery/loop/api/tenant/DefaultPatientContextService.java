package app.recovery.loop.api.tenant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.recovery.loop.api.patient.PatientProfile;
import app.recovery.loop.api.patient.PatientProfileRepository;

@Service
public class DefaultPatientContextService {

	public static final String LOCAL_DEFAULT_TENANT_SLUG = "local-default";
	public static final String LOCAL_DEFAULT_TENANT_NAME = "RecoveryLoop Local";
	public static final String LOCAL_DEFAULT_PATIENT_NAME = "Local Patient";

	private final TenantRepository tenantRepository;
	private final PatientProfileRepository patientProfileRepository;

	DefaultPatientContextService(TenantRepository tenantRepository, PatientProfileRepository patientProfileRepository) {
		this.tenantRepository = tenantRepository;
		this.patientProfileRepository = patientProfileRepository;
	}

	@Transactional
	public DefaultPatientContext resolve() {
		Tenant tenant = resolveDefaultTenant();
		PatientProfile patientProfile = resolveDefaultPatientProfile(tenant);
		return new DefaultPatientContext(tenant, patientProfile);
	}

	private Tenant resolveDefaultTenant() {
		return tenantRepository.findBySlug(LOCAL_DEFAULT_TENANT_SLUG)
				.orElseGet(() -> {
					Tenant tenant = new Tenant();
					tenant.setName(LOCAL_DEFAULT_TENANT_NAME);
					tenant.setSlug(LOCAL_DEFAULT_TENANT_SLUG);
					tenant.setStatus(TenantStatus.ACTIVE);
					return tenantRepository.save(tenant);
				});
	}

	private PatientProfile resolveDefaultPatientProfile(Tenant tenant) {
		return patientProfileRepository.findByTenantIdAndDisplayName(tenant.getId(), LOCAL_DEFAULT_PATIENT_NAME)
				.orElseGet(() -> {
					PatientProfile patientProfile = new PatientProfile();
					patientProfile.setTenantId(tenant.getId());
					patientProfile.setDisplayName(LOCAL_DEFAULT_PATIENT_NAME);
					return patientProfileRepository.save(patientProfile);
				});
	}
}
