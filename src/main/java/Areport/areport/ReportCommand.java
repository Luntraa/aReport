package Areport.areport;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public final class ReportCommand implements CommandExecutor {
    private final Areport plugin;
    private final ReportGui reportGui;
    private final ReportManager reportManager;
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    public ReportCommand(Areport plugin, ReportGui reportGui, ReportManager reportManager) {
        this.plugin = plugin;
        this.reportGui = reportGui;
        this.reportManager = reportManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player reporter)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }

        if (args.length < 1) {
            reporter.sendMessage(color(message("messages.usage.report", "messages.usage.report", "&cUsage: /report <player_name> <reason>")));
            return true;
        }

        Player reportedPlayer = Bukkit.getPlayerExact(args[0]);
        if (reportedPlayer == null || !reportedPlayer.isOnline()) {
            reporter.sendMessage(color(message("messages.player-not-found", "messages.player-not-found", "§cPlayer not found or offline.")));
            return true;
        }

        if (reportedPlayer.getUniqueId().equals(reporter.getUniqueId())) {
            reporter.sendMessage(color(plugin.getConfig().getString("messages.cannot-report-self", "&cYou cannot report yourself.")));
            return true;
        }

        if (args.length == 1) {
            reportGui.openReportReasons(reporter, reportedPlayer);
            return true;
        }

        String reason = IntStream.range(1, args.length)
                .mapToObj(index -> args[index])
                .collect(Collectors.joining(" "));
        submitReport(reporter, reportedPlayer, reason);
        return true;
    }

    public void submitReport(Player reporter, Player reportedPlayer, String reason) {
        long now = System.currentTimeMillis();
        long lastReport = cooldowns.getOrDefault(reporter.getUniqueId(), 0L);
        long cooldownMillis = plugin.getConfig().getLong("report-cooldown-seconds", 60L) * 1_000L;
        long remainingMillis = cooldownMillis - (now - lastReport);
        if (remainingMillis > 0L) {
            long remainingSeconds = Math.max(1L, (long) Math.ceil(remainingMillis / 1_000.0D));
            reporter.sendMessage(color(message("messages.cooldown-message", "messages.cooldown", "&cPlease wait before reporting again.")
                    .replace("{time}", String.valueOf(remainingSeconds))));
            return;
        }
        String timestamp = Instant.now().toString();

        cooldowns.put(reporter.getUniqueId(), now);
        reportManager.createReport(reporter, reportedPlayer, reason, timestamp);
        sendReportWebhook(reporter, reportedPlayer, reason, timestamp);
        reporter.sendMessage(color(message("messages.report-success", "messages.report-sent", "&aYour report has been submitted successfully!")));
    }

    private void sendReportWebhook(Player reporter, Player reportedPlayer, String reason, String timestamp) {
        String webhookUrl = plugin.getConfig().getString("webhook-url", "");
        if (webhookUrl == null || webhookUrl.isBlank() || webhookUrl.equals("YOUR_DISCORD_WEBHOOK_URL_HERE")) {
            plugin.getLogger().warning("Discord webhook URL is not configured.");
            return;
        }

        String reporterName = reporter.getName();
        String reporterUuid = reporter.getUniqueId().toString();
        String reportedName = reportedPlayer.getName();
        String reportedUuid = reportedPlayer.getUniqueId().toString();

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                postWebhook(webhookUrl, buildPayload(reporterName, reporterUuid, reportedName, reportedUuid, reason, timestamp));
            } catch (IOException exception) {
                plugin.getLogger().warning("Failed to send report webhook: " + exception.getMessage());
            }
        });
    }

    private void postWebhook(String webhookUrl, String payload) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) URI.create(webhookUrl).toURL().openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(10_000);
            connection.setDoOutput(true);

            try (OutputStream outputStream = connection.getOutputStream()) {
                outputStream.write(payload.getBytes(StandardCharsets.UTF_8));
            }

            int responseCode = connection.getResponseCode();
            if (responseCode < 200 || responseCode >= 300) {
                throw new IOException("Discord returned HTTP " + responseCode);
            }
        } finally {
            connection.disconnect();
        }
    }

    private String buildPayload(String reporterName, String reporterUuid, String reportedName, String reportedUuid, String reason, String timestamp) {
        ConfigurationSection embed = plugin.getDiscordConfig().getConfigurationSection("embed-states.new-report");
        if (embed == null || !embed.getBoolean("enabled", true)) {
            return buildDefaultPayload(reporterName, reporterUuid, reportedName, reportedUuid, reason, timestamp);
        }

        StringBuilder payload = new StringBuilder();
        payload.append("{\"embeds\":[{");
        appendJsonProperty(payload, "title", placeholders(embed.getString("title", "New Player Report"), reporterName, reporterUuid, reportedName, reportedUuid, reason, timestamp));
        appendJsonNumber(payload, "color", parseHexColor(embed.getString("color", "#FF0000")));

        ConfigurationSection author = embed.getConfigurationSection("author");
        if (author != null && !author.getString("name", "").isBlank()) {
            appendRawProperty(payload, "author", "{\"name\":\"" + escapeJson(placeholders(author.getString("name", ""), reporterName, reporterUuid, reportedName, reportedUuid, reason, timestamp)) + "\""
                    + optionalJsonProperty("icon_url", placeholders(author.getString("icon_url", ""), reporterName, reporterUuid, reportedName, reportedUuid, reason, timestamp))
                    + "}");
        }

        appendOptionalJsonProperty(payload, "description", placeholders(embed.getString("description", ""), reporterName, reporterUuid, reportedName, reportedUuid, reason, timestamp));
        appendRawProperty(payload, "thumbnail", thumbnailJson(placeholders(embed.getString("thumbnail_url", ""), reporterName, reporterUuid, reportedName, reportedUuid, reason, timestamp)));
        appendRawProperty(payload, "fields", buildFields(embed.getMapList("fields"), reporterName, reporterUuid, reportedName, reportedUuid, reason, timestamp));

        ConfigurationSection footer = embed.getConfigurationSection("footer");
        if (footer != null && !footer.getString("text", "").isBlank()) {
            appendRawProperty(payload, "footer", "{\"text\":\"" + escapeJson(placeholders(footer.getString("text", ""), reporterName, reporterUuid, reportedName, reportedUuid, reason, timestamp)) + "\"}");
        }

        if (embed.getBoolean("timestamp", false)) {
            appendJsonProperty(payload, "timestamp", timestamp);
        }

        removeTrailingComma(payload);
        payload.append("}]}");
        return payload.toString();
    }

    private String buildDefaultPayload(String reporterName, String reporterUuid, String reportedName, String reportedUuid, String reason, String timestamp) {
        return "{\"embeds\":[{\"title\":\"New Player Report\",\"color\":16711680,\"fields\":["
                + "{\"name\":\"Reporter\",\"value\":\"" + escapeJson(reporterName + " (" + reporterUuid + ")") + "\",\"inline\":false},"
                + "{\"name\":\"Reported Player\",\"value\":\"" + escapeJson(reportedName + " (" + reportedUuid + ")") + "\",\"inline\":false},"
                + "{\"name\":\"Reason\",\"value\":\"" + escapeJson(reason) + "\",\"inline\":false},"
                + "{\"name\":\"Timestamp\",\"value\":\"" + escapeJson(timestamp) + "\",\"inline\":false}"
                + "]}]}";
    }

    private String buildFields(List<Map<?, ?>> fields, String reporterName, String reporterUuid, String reportedName, String reportedUuid, String reason, String timestamp) {
        if (fields.isEmpty()) {
            return buildDefaultFields(reporterName, reporterUuid, reportedName, reportedUuid, reason, timestamp);
        }

        StringBuilder builder = new StringBuilder("[");
        for (Map<?, ?> field : fields) {
            String name = placeholders(fieldValue(field, "name", ""), reporterName, reporterUuid, reportedName, reportedUuid, reason, timestamp);
            String value = placeholders(fieldValue(field, "value", ""), reporterName, reporterUuid, reportedName, reportedUuid, reason, timestamp);
            boolean inline = Boolean.parseBoolean(fieldValue(field, "inline", "false"));
            builder.append("{\"name\":\"").append(escapeJson(name)).append("\",")
                    .append("\"value\":\"").append(escapeJson(value)).append("\",")
                    .append("\"inline\":").append(inline).append("},");
        }
        removeTrailingComma(builder);
        builder.append("]");
        return builder.toString();
    }

    private String fieldValue(Map<?, ?> field, String key, String defaultValue) {
        Object value = field.get(key);
        return value == null ? defaultValue : String.valueOf(value);
    }

    private String buildDefaultFields(String reporterName, String reporterUuid, String reportedName, String reportedUuid, String reason, String timestamp) {
        return "["
                + "{\"name\":\"Reporter\",\"value\":\"" + escapeJson(reporterName + " (" + reporterUuid + ")") + "\",\"inline\":false},"
                + "{\"name\":\"Reported Player\",\"value\":\"" + escapeJson(reportedName + " (" + reportedUuid + ")") + "\",\"inline\":false},"
                + "{\"name\":\"Reason\",\"value\":\"" + escapeJson(reason) + "\",\"inline\":false},"
                + "{\"name\":\"Timestamp\",\"value\":\"" + escapeJson(timestamp) + "\",\"inline\":false}"
                + "]";
    }

    private String placeholders(String value, String reporterName, String reporterUuid, String reportedName, String reportedUuid, String reason, String timestamp) {
        return value
                .replace("{reporter}", reporterName)
                .replace("{reporter_uuid}", reporterUuid)
                .replace("{reported}", reportedName)
                .replace("{reported_uuid}", reportedUuid)
                .replace("{reason}", reason)
                .replace("{timestamp}", timestamp);
    }

    private String message(String primaryPath, String fallbackPath, String defaultValue) {
        String primary = plugin.getConfig().getString(primaryPath);
        if (primary != null) {
            return primary;
        }
        return plugin.getConfig().getString(fallbackPath, defaultValue);
    }

    private String color(String value) {
        return ChatColor.translateAlternateColorCodes('&', value);
    }

    private int parseHexColor(String value) {
        try {
            return Integer.parseInt(value.replace("#", ""), 16);
        } catch (NumberFormatException exception) {
            return 0xFF0000;
        }
    }

    private void appendJsonProperty(StringBuilder builder, String key, String value) {
        builder.append("\"").append(key).append("\":\"").append(escapeJson(value)).append("\",");
    }

    private void appendJsonNumber(StringBuilder builder, String key, int value) {
        builder.append("\"").append(key).append("\":").append(value).append(",");
    }

    private void appendRawProperty(StringBuilder builder, String key, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        builder.append("\"").append(key).append("\":").append(value).append(",");
    }

    private void appendOptionalJsonProperty(StringBuilder builder, String key, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        appendJsonProperty(builder, key, value);
    }

    private String optionalJsonProperty(String key, String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return ",\"" + key + "\":\"" + escapeJson(value) + "\"";
    }

    private String thumbnailJson(String url) {
        if (url == null || url.isBlank()) {
            return "";
        }
        return "{\"url\":\"" + escapeJson(url) + "\"}";
    }

    private void removeTrailingComma(StringBuilder builder) {
        if (!builder.isEmpty() && builder.charAt(builder.length() - 1) == ',') {
            builder.deleteCharAt(builder.length() - 1);
        }
    }

    private String escapeJson(String value) {
        StringBuilder escaped = new StringBuilder();
        for (char character : value.toCharArray()) {
            switch (character) {
                case '"' -> escaped.append("\\\"");
                case '\\' -> escaped.append("\\\\");
                case '\b' -> escaped.append("\\b");
                case '\f' -> escaped.append("\\f");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> {
                    if (character < 0x20) {
                        escaped.append(String.format("\\u%04x", (int) character));
                    } else {
                        escaped.append(character);
                    }
                }
            }
        }
        return escaped.toString();
    }
}
