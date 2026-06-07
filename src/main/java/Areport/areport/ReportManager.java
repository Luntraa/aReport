package Areport.areport;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class ReportManager {
    private final Areport plugin;
    private final File reportsFile;
    private FileConfiguration reportsConfig;

    public ReportManager(Areport plugin) {
        this.plugin = plugin;
        this.reportsFile = new File(plugin.getDataFolder(), "reports.yml");
        load();
    }

    public PlayerReport createReport(Player reporter, Player reportedPlayer, String reason, String timestamp) {
        int id = reportsConfig.getInt("next-id", 1);
        reportsConfig.set("next-id", id + 1);

        PlayerReport report = new PlayerReport(
                id,
                reporter.getName(),
                reporter.getUniqueId(),
                reportedPlayer.getName(),
                reportedPlayer.getUniqueId(),
                reason,
                timestamp,
                "OPEN",
                "",
                ""
        );

        saveReport(report);
        return report;
    }

    public List<PlayerReport> getReports(boolean openOnly) {
        List<PlayerReport> reports = new ArrayList<>();
        ConfigurationSection section = reportsConfig.getConfigurationSection("reports");
        if (section == null) {
            return reports;
        }

        for (String key : section.getKeys(false)) {
            PlayerReport report = getReport(Integer.parseInt(key));
            if (report != null && (!openOnly || report.isOpen())) {
                reports.add(report);
            }
        }

        reports.sort(Comparator.comparingInt(PlayerReport::getId).reversed());
        return reports;
    }

    public PlayerReport getReport(int id) {
        String path = "reports." + id;
        if (!reportsConfig.contains(path)) {
            return null;
        }

        return new PlayerReport(
                id,
                reportsConfig.getString(path + ".reporter.name", "Unknown"),
                UUID.fromString(reportsConfig.getString(path + ".reporter.uuid")),
                reportsConfig.getString(path + ".reported.name", "Unknown"),
                UUID.fromString(reportsConfig.getString(path + ".reported.uuid")),
                reportsConfig.getString(path + ".reason", ""),
                reportsConfig.getString(path + ".timestamp", ""),
                reportsConfig.getString(path + ".status", "OPEN"),
                reportsConfig.getString(path + ".reviewed-by", ""),
                reportsConfig.getString(path + ".reviewed-at", "")
        );
    }

    public void markReviewed(int id, Player staff) {
        PlayerReport report = getReport(id);
        if (report == null || !report.isOpen()) {
            return;
        }

        report.markReviewed(staff.getName(), Instant.now().toString());
        saveReport(report);
    }

    private void load() {
        if (!reportsFile.exists()) {
            try {
                plugin.getDataFolder().mkdirs();
                reportsFile.createNewFile();
            } catch (IOException exception) {
                plugin.getLogger().warning("Could not create reports.yml: " + exception.getMessage());
            }
        }
        reportsConfig = YamlConfiguration.loadConfiguration(reportsFile);
        if (!reportsConfig.contains("next-id")) {
            reportsConfig.set("next-id", 1);
            save();
        }
    }

    private void saveReport(PlayerReport report) {
        String path = "reports." + report.getId();
        reportsConfig.set(path + ".reporter.name", report.getReporterName());
        reportsConfig.set(path + ".reporter.uuid", report.getReporterUuid().toString());
        reportsConfig.set(path + ".reported.name", report.getReportedName());
        reportsConfig.set(path + ".reported.uuid", report.getReportedUuid().toString());
        reportsConfig.set(path + ".reason", report.getReason());
        reportsConfig.set(path + ".timestamp", report.getTimestamp());
        reportsConfig.set(path + ".status", report.getStatus());
        reportsConfig.set(path + ".reviewed-by", report.getReviewedBy());
        reportsConfig.set(path + ".reviewed-at", report.getReviewedAt());
        save();
    }

    private void save() {
        try {
            reportsConfig.save(reportsFile);
        } catch (IOException exception) {
            plugin.getLogger().warning("Could not save reports.yml: " + exception.getMessage());
        }
    }
}
