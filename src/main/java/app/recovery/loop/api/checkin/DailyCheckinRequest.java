package app.recovery.loop.api.checkin;

import java.time.LocalDate;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record DailyCheckinRequest(
		@NotNull LocalDate checkinDate,
		@NotNull @Min(0) @Max(10) Integer painLevel,
		@NotNull @Min(0) @Max(10) Integer fatigueLevel,
		@Size(max = 80) String bowelStatus,
		@Min(0) Integer urineNightEvents,
		@NotNull @Min(0) @Max(10) Integer paresthesiaLevel,
		@Size(max = 80) String mood,
		@Size(max = 4000) String notes
) {
}
