package app.recovery.loop.api.tenant;

import app.recovery.loop.api.patient.PatientProfile;

public record DefaultPatientContext(Tenant tenant, PatientProfile patientProfile) {
}
