package Areport.areport;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.Objects;

public final class Areport extends JavaPlugin {
    private FileConfiguration discordConfig;
    private FileConfiguration guiConfig;
    private ReportManager reportManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveResource("discord.yml", false);
        saveResource("gui.yml", false);
        loadExtraConfigs();
        reportManager = new ReportManager(this);

        ReportGui reportGui = new ReportGui(this);
        ReportCommand reportCommand = new ReportCommand(this, reportGui, reportManager);
        ReportListCommand reportListCommand = new ReportListCommand(this, reportGui);
        reportGui.setReportCommand(reportCommand);
        reportGui.setReportManager(reportManager);
        Objects.requireNonNull(getCommand("report"), "report command is not defined in plugin.yml").setExecutor(reportCommand);
        Objects.requireNonNull(getCommand("reportlist"), "reportlist command is not defined in plugin.yml").setExecutor(reportListCommand);
        getServer().getPluginManager().registerEvents(reportGui, this);
    }

    public FileConfiguration getDiscordConfig() {
        return discordConfig;
    }

    public FileConfiguration getGuiConfig() {
        return guiConfig;
    }

    public ReportManager getReportManager() {
        return reportManager;
    }

    private void loadExtraConfigs() {
        discordConfig = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "discord.yml"));
        guiConfig = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "gui.yml"));
    }
}
