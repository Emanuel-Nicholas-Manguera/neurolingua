package app.neurolingua.mobile;

import java.time.LocalDateTime;

record IntakeRecord(long id, long medicationId, LocalDateTime scheduledFor,
                    Status status, LocalDateTime recordedAt) {
    enum Status {
        TAKEN("taken"),
        SKIPPED("skipped");

        final String storageValue;

        Status(String storageValue) {
            this.storageValue = storageValue;
        }

        static Status fromStorage(String value) {
            for (Status status : values()) {
                if (status.storageValue.equals(value)) return status;
            }
            throw new IllegalArgumentException("Unknown medication intake status: " + value);
        }
    }
}
