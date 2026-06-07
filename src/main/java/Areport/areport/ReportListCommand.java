package Areport.areport;

import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class ReportListCommand implements CommandExecutor {
    private final Areport plugin;
    private final ReportGui reportGui;

    public ReportListCommand(Areport plugin, ReportGui reportGui) {
        this.plugin = plugin;
        this.reportGui = reportGui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }

        if (!player.hasPermission("areport.reportlist")) {
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', plugin.getConfig().getString("messages.no-permission", "&cYou do not have permission.")));
            return true;
        }

        reportGui.openReportList(player);
        return true;
    }
}
