package Areport.areport;

import java.util.UUID;

public final class PlayerReport {
    private final int id;
    private final String reporterName;
    private final UUID reporterUuid;
    private final String reportedName;
    private final UUID reportedUuid;
    private final String reason;
    private final String timestamp;
    private String status;
    private String reviewedBy;
    private String reviewedAt;

    public PlayerReport(int id, String reporterName, UUID reporterUuid, String reportedName, UUID reportedUuid, String reason, String timestamp, String status, String reviewedBy, String reviewedAt) {
        this.id = id;
        this.reporterName = reporterName;
        this.reporterUuid = reporterUuid;
        this.reportedName = reportedName;
        this.reportedUuid = reportedUuid;
        this.reason = reason;
        this.timestamp = timestamp;
        this.status = status;
        this.reviewedBy = reviewedBy;
        this.reviewedAt = reviewedAt;
    }

    public int getId() {
        return id;
    }

    public String getReporterName() {
        return reporterName;
    }

    public UUID getReporterUuid() {
        return reporterUuid;
    }

    public String getReportedName() {
        return reportedName;
    }

    public UUID getReportedUuid() {
        return reportedUuid;
    }

    public String getReason() {
        return reason;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public String getStatus() {
        return status;
    }

    public String getReviewedBy() {
        return reviewedBy;
    }

    public String getReviewedAt() {
        return reviewedAt;
    }

    public boolean isOpen() {
        return "OPEN".equalsIgnoreCase(status);
    }

    public void markReviewed(String staffName, String reviewedAt) {
        this.status = "REVIEWED";
        this.reviewedBy = staffName;
        this.reviewedAt = reviewedAt;
    }
}
