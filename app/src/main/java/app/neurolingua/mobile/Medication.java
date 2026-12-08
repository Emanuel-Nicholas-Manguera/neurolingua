package app.neurolingua.mobile;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;

record Medication(long id, String name, String dose, String instructions, LocalDate startDate,
                  LocalDate endDate, Recurrence recurrence, DayOfWeek dayOfWeek,
                  LocalTime time, boolean active) {
    enum Recurrence {
        DAILY("daily"),
        WEEKLY("weekly"),
        AS_NEEDED("as_needed");

        final String storageValue;

        Recurrence(String storageValue) {
            this.storageValue = storageValue;
        }

        static Recurrence fromStorage(String value) {
            for (Recurrence recurrence : values()) {
                if (recurrence.storageValue.equals(value)) return recurrence;
            }
            throw new IllegalArgumentException("Unknown medication recurrence: " + value);
        }
    }

    Medication {
        if (id < 0) throw new IllegalArgumentException("Medication id cannot be negative");
        if (name == null || name.trim().isEmpty()) throw new IllegalArgumentException("Medication name is required");
        if (dose == null || dose.trim().isEmpty()) throw new IllegalArgumentException("Dose is required");
        if (instructions == null) throw new IllegalArgumentException("Instructions cannot be null");
        if (startDate == null) throw new IllegalArgumentException("Start date is required");
        if (endDate != null && endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("End date cannot be before start date");
        }
        if (recurrence == null) throw new IllegalArgumentException("Recurrence is required");
        if (recurrence == Recurrence.DAILY && (dayOfWeek != null || time == null)) {
            throw new IllegalArgumentException("Daily medication requires a time and no weekday");
        }
        if (recurrence == Recurrence.WEEKLY && (dayOfWeek == null || time == null)) {
            throw new IllegalArgumentException("Weekly medication requires a weekday and time");
        }
        if (recurrence == Recurrence.AS_NEEDED && (dayOfWeek != null || time != null)) {
            throw new IllegalArgumentException("As-needed medication cannot have a scheduled time");
        }
    }

    boolean scheduledOn(LocalDate date) {
        if (!active || date.isBefore(startDate) || (endDate != null && date.isAfter(endDate))) return false;
        return switch (recurrence) {
            case DAILY -> true;
            case WEEKLY -> dayOfWeek == date.getDayOfWeek();
            case AS_NEEDED -> false;
        };
    }
}
