package Areport.areport;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ReportGui implements Listener {
    private static final Pattern HEX_PATTERN = Pattern.compile("&#([A-Fa-f0-9]{6})");

    private final Areport plugin;
    private final Map<UUID, String> openTargets = new HashMap<>();
    private final Map<UUID, Map<Integer, Integer>> reportListSlots = new HashMap<>();
    private final Map<UUID, Integer> openReportDetails = new HashMap<>();
    private ReportCommand reportCommand;
    private ReportManager reportManager;

    public ReportGui(Areport plugin) {
        this.plugin = plugin;
    }

    public void setReportCommand(ReportCommand reportCommand) {
        this.reportCommand = reportCommand;
    }

    public void setReportManager(ReportManager reportManager) {
        this.reportManager = reportManager;
    }

    public void openReportReasons(Player reporter, Player reportedPlayer) {
        ConfigurationSection section = plugin.getGuiConfig().getConfigurationSection("report-reasons");
        if (section == null) {
            reporter.sendMessage(ChatColor.RED + "Report GUI is not configured.");
            return;
        }

        String title = color(section.getString("title", "&cReport: &f{player}").replace("{player}", reportedPlayer.getName()));
        int size = section.getInt("size", 27);
        Inventory inventory = Bukkit.createInventory(null, size, title);

        addFillerItems(inventory, section.getConfigurationSection("filler-item"));
        addReasonItems(inventory, section.getConfigurationSection("reasons"));

        openTargets.put(reporter.getUniqueId(), reportedPlayer.getName());
        reporter.openInventory(inventory);
    }

    public void openReportList(Player staff) {
        ConfigurationSection section = plugin.getGuiConfig().getConfigurationSection("report-list");
        String title = color(section == null ? "&8Aktif Raporlar" : section.getString("title", "&8Aktif Raporlar"));
        int size = section == null ? 54 : section.getInt("size", 54);
        Inventory inventory = Bukkit.createInventory(null, size, title);

        addFillerItems(inventory, section == null ? null : section.getConfigurationSection("filler-item"));

        List<Integer> slots = section == null ? defaultReportSlots() : section.getIntegerList("report-slots");
        if (slots.isEmpty()) {
            slots = defaultReportSlots();
        }

        List<PlayerReport> reports = reportManager.getReports(true);
        Map<Integer, Integer> slotToReportId = new HashMap<>();
        if (reports.isEmpty()) {
            addStaticItem(inventory, section == null ? null : section.getConfigurationSection("items.no-reports"), 22, Material.BARRIER, "&cAktif rapor yok.", List.of("&7Şu anda incelenecek rapor bulunmuyor."));
        } else {
            for (int index = 0; index < reports.size() && index < slots.size(); index++) {
                int slot = slots.get(index);
                PlayerReport report = reports.get(index);
                inventory.setItem(slot, createReportItem(report));
                slotToReportId.put(slot, report.getId());
            }
        }

        reportListSlots.put(staff.getUniqueId(), slotToReportId);
        openReportDetails.remove(staff.getUniqueId());
        staff.openInventory(inventory);
    }

    private void openReportDetail(Player staff, PlayerReport report) {
        ConfigurationSection section = plugin.getGuiConfig().getConfigurationSection("report-detail");
        String title = color((section == null ? "&8Rapor Detayı: &7#{id}" : section.getString("title", "&8Rapor Detayı: &7#{id}")).replace("{id}", String.valueOf(report.getId())));
        int size = section == null ? 27 : section.getInt("size", 27);
        Inventory inventory = Bukkit.createInventory(null, size, title);

        addFillerItems(inventory, section == null ? null : section.getConfigurationSection("filler-item"));
        addReportInfoItem(inventory, report, section == null ? null : section.getConfigurationSection("items.info"));
        addReviewedButton(inventory, section == null ? null : section.getConfigurationSection("items.mark-reviewed"));
        addBackButton(inventory, section == null ? null : section.getConfigurationSection("items.back-button"));

        openReportDetails.put(staff.getUniqueId(), report.getId());
        reportListSlots.remove(staff.getUniqueId());
        staff.openInventory(inventory);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player reporter)) {
            return;
        }

        if (handleReportListClick(reporter, event)) {
            return;
        }

        if (handleReportDetailClick(reporter, event)) {
            return;
        }

        String targetName = openTargets.get(reporter.getUniqueId());
        if (targetName == null) {
            return;
        }

        event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if (clickedItem == null || clickedItem.getType().isAir()) {
            return;
        }

        String reason = getReasonBySlot(event.getRawSlot());
        if (reason == null) {
            return;
        }

        Player reportedPlayer = Bukkit.getPlayerExact(targetName);
        if (reportedPlayer == null || !reportedPlayer.isOnline()) {
            reporter.closeInventory();
            reporter.sendMessage(color(plugin.getConfig().getString("messages.player-not-found", "&cPlayer not found or offline.")));
            openTargets.remove(reporter.getUniqueId());
            return;
        }

        reporter.closeInventory();
        openTargets.remove(reporter.getUniqueId());
        reportCommand.submitReport(reporter, reportedPlayer, reason);
    }

    private boolean handleReportListClick(Player staff, InventoryClickEvent event) {
        Map<Integer, Integer> slotToReportId = reportListSlots.get(staff.getUniqueId());
        if (slotToReportId == null) {
            return false;
        }

        event.setCancelled(true);
        Integer reportId = slotToReportId.get(event.getRawSlot());
        if (reportId == null) {
            return true;
        }

        PlayerReport report = reportManager.getReport(reportId);
        if (report == null || !report.isOpen()) {
            staff.sendMessage(color(plugin.getConfig().getString("messages.report-not-found", "&cBu rapor bulunamadı veya zaten incelendi.")));
            openReportList(staff);
            return true;
        }

        openReportDetail(staff, report);
        return true;
    }

    private boolean handleReportDetailClick(Player staff, InventoryClickEvent event) {
        Integer reportId = openReportDetails.get(staff.getUniqueId());
        if (reportId == null) {
            return false;
        }

        event.setCancelled(true);
        ConfigurationSection section = plugin.getGuiConfig().getConfigurationSection("report-detail.items");
        int markReviewedSlot = section == null ? 15 : section.getInt("mark-reviewed.slot", 15);
        int backSlot = section == null ? 11 : section.getInt("back-button.slot", 11);

        if (event.getRawSlot() == backSlot) {
            openReportList(staff);
            return true;
        }

        if (event.getRawSlot() != markReviewedSlot) {
            return true;
        }

        if (!staff.hasPermission("areport.review")) {
            staff.sendMessage(color(plugin.getConfig().getString("messages.no-permission", "&cBu işlemi yapmak için yetkin yok.")));
            return true;
        }

        reportManager.markReviewed(reportId, staff);
        staff.sendMessage(color(plugin.getConfig().getString("messages.report-reviewed", "&aRapor incelendi olarak işaretlendi.")));
        openReportList(staff);
        return true;
    }

    private void addFillerItems(Inventory inventory, ConfigurationSection fillerSection) {
        if (fillerSection == null || !fillerSection.getBoolean("enabled", false)) {
            return;
        }

        Material material = material(fillerSection.getString("material", "GRAY_STAINED_GLASS_PANE"));
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(fillerSection.getString("display-name", " ")));
            item.setItemMeta(meta);
        }

        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, item);
        }
    }

    private void addReasonItems(Inventory inventory, ConfigurationSection reasonsSection) {
        if (reasonsSection == null) {
            return;
        }

        for (String reasonKey : reasonsSection.getKeys(false)) {
            ConfigurationSection reasonSection = reasonsSection.getConfigurationSection(reasonKey);
            if (reasonSection == null) {
                continue;
            }

            int slot = reasonSection.getInt("slot", -1);
            if (slot < 0 || slot >= inventory.getSize()) {
                continue;
            }

            ItemStack item = new ItemStack(material(reasonSection.getString("material", "PAPER")));
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(color(reasonSection.getString("display-name", reasonKey)));
                meta.setLore(colorList(reasonSection.getStringList("lore")));
                item.setItemMeta(meta);
            }
            inventory.setItem(slot, item);
        }
    }

    private ItemStack createReportItem(PlayerReport report) {
        ConfigurationSection template = plugin.getGuiConfig().getConfigurationSection("report-item-template");
        Material material = material(template == null ? "PLAYER_HEAD" : template.getString("material", "PLAYER_HEAD"));
        String displayName = template == null ? "&eRapor #{id} &7({reported})" : template.getString("display-name", "&eRapor #{id} &7({reported})");
        List<String> lore = template == null ? List.of(
                "&7Raporlayan: &f{reporter}",
                "&7Raporlanan: &c{reported}",
                "&7Sebep: &e{reason}",
                "&7Tarih: &f{timestamp}",
                "",
                "&aDetaylar için tıkla."
        ) : template.getStringList("lore");
        return createItem(material, replaceReportPlaceholders(displayName, report), replaceReportPlaceholders(lore, report));
    }

    private void addReportInfoItem(Inventory inventory, PlayerReport report, ConfigurationSection section) {
        int slot = section == null ? 13 : section.getInt("slot", 13);
        Material material = material(section == null ? "PAPER" : section.getString("material", "PAPER"));
        String displayName = section == null ? "&9Rapor Bilgileri" : section.getString("display-name", "&9Rapor Bilgileri");
        List<String> lore = section == null ? List.of(
                "&7ID: &f#{id}",
                "&7Raporlayan: &f{reporter}",
                "&7Raporlanan: &c{reported}",
                "&7Sebep: &e{reason}",
                "&7Tarih: &f{timestamp}",
                "&7Durum: &a{status}"
        ) : section.getStringList("lore");
        inventory.setItem(slot, createItem(material, replaceReportPlaceholders(displayName, report), replaceReportPlaceholders(lore, report)));
    }

    private void addReviewedButton(Inventory inventory, ConfigurationSection section) {
        addStaticItem(inventory, section, 15, Material.EMERALD_BLOCK, "&aİncelendi Olarak İşaretle", List.of("&7Bu raporu aktif listeden kaldırır.", "", "&aİşaretlemek için tıkla."));
    }

    private void addBackButton(Inventory inventory, ConfigurationSection section) {
        addStaticItem(inventory, section, 11, Material.ARROW, "&cGeri Dön", List.of("&7Aktif rapor listesine dön."));
    }

    private void addStaticItem(Inventory inventory, ConfigurationSection section, int defaultSlot, Material defaultMaterial, String defaultName, List<String> defaultLore) {
        int slot = section == null ? defaultSlot : section.getInt("slot", defaultSlot);
        if (slot < 0 || slot >= inventory.getSize()) {
            return;
        }
        Material material = section == null ? defaultMaterial : material(section.getString("material", defaultMaterial.name()));
        String displayName = section == null ? defaultName : section.getString("display-name", defaultName);
        List<String> lore = section == null ? defaultLore : section.getStringList("lore");
        inventory.setItem(slot, createItem(material, displayName, lore));
    }

    private ItemStack createItem(Material material, String displayName, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(displayName));
            meta.setLore(colorList(lore));
            item.setItemMeta(meta);
        }
        return item;
    }

    private String getReasonBySlot(int slot) {
        ConfigurationSection reasonsSection = plugin.getGuiConfig().getConfigurationSection("report-reasons.reasons");
        if (reasonsSection == null) {
            return null;
        }

        for (String reasonKey : reasonsSection.getKeys(false)) {
            ConfigurationSection reasonSection = reasonsSection.getConfigurationSection(reasonKey);
            if (reasonSection != null && reasonSection.getInt("slot", -1) == slot) {
                return plugin.getConfig().getString("report-reason-names." + reasonKey, reasonKey);
            }
        }
        return null;
    }

    private Material material(String materialName) {
        Material material = Material.matchMaterial(materialName);
        return material == null ? Material.PAPER : material;
    }

    private List<Integer> defaultReportSlots() {
        return List.of(10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25);
    }

    private String replaceReportPlaceholders(String value, PlayerReport report) {
        return value
                .replace("{id}", String.valueOf(report.getId()))
                .replace("{reporter}", report.getReporterName())
                .replace("{reported}", report.getReportedName())
                .replace("{reason}", report.getReason())
                .replace("{timestamp}", report.getTimestamp())
                .replace("{status}", statusName(report.getStatus()))
                .replace("{reviewed_by}", report.getReviewedBy())
                .replace("{reviewed_at}", report.getReviewedAt());
    }

    private List<String> replaceReportPlaceholders(List<String> lines, PlayerReport report) {
        List<String> replaced = new ArrayList<>();
        for (String line : lines) {
            replaced.add(replaceReportPlaceholders(line, report));
        }
        return replaced;
    }

    private String statusName(String status) {
        return switch (status.toUpperCase()) {
            case "REVIEWED" -> plugin.getConfig().getString("status-names.REVIEWED", "İncelendi");
            case "OPEN" -> plugin.getConfig().getString("status-names.OPEN", "Aktif");
            default -> status;
        };
    }

    private List<String> colorList(List<String> lines) {
        List<String> colored = new ArrayList<>();
        for (String line : lines) {
            colored.add(color(line));
        }
        return colored;
    }

    private String color(String value) {
        Matcher matcher = HEX_PATTERN.matcher(value);
        StringBuilder builder = new StringBuilder();
        while (matcher.find()) {
            String hex = matcher.group(1);
            matcher.appendReplacement(builder, ChatColor.COLOR_CHAR + "x"
                    + ChatColor.COLOR_CHAR + hex.charAt(0)
                    + ChatColor.COLOR_CHAR + hex.charAt(1)
                    + ChatColor.COLOR_CHAR + hex.charAt(2)
                    + ChatColor.COLOR_CHAR + hex.charAt(3)
                    + ChatColor.COLOR_CHAR + hex.charAt(4)
                    + ChatColor.COLOR_CHAR + hex.charAt(5));
        }
        matcher.appendTail(builder);
        return ChatColor.translateAlternateColorCodes('&', builder.toString());
    }
}
