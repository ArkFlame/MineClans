package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.menus.PerksMenu;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.services.PerkService;

public final class PerksFeature extends FeatureCommand {
    public PerksFeature(MineClans plugin) {
        super(plugin, "perks", PerkService.FEATURE);
    }

    @Override
    public void execute(Player player, String[] args) {
        Faction faction = faction(player, false);
        if (faction == null) {
            return;
        }
        PerkService service = plugin.getPerkService();
        if (args.length >= 1 && "buy".equalsIgnoreCase(args[0])) {
            if (args.length != 2) {
                send(player, "perks.usage");
                return;
            }
            PerkService.Perk perk = service.perk(args[1]);
            if (perk == null) {
                send(player, "perks.missing", "%perk%", args[1]);
                return;
            }
            service.purchase(faction, player, perk, null);
            return;
        }
        if (args.length != 0) {
            send(player, "perks.usage");
            return;
        }
        service.load(faction, () -> MineClans.runForEntity(player, () -> {
            if (player.isOnline()) {
                new PerksMenu(service, faction, player).openInventory(player);
            }
        }));
    }

    @Override
    public List<String> complete(Player player, String[] args) {
        if (args.length == 1) {
            return Collections.singletonList("buy");
        }
        if (args.length == 2 && "buy".equalsIgnoreCase(args[0])) {
            List<String> keys = new ArrayList<>();
            for (PerkService.Perk perk : plugin.getPerkService().perks()) {
                keys.add(perk.key.toLowerCase(Locale.ROOT));
            }
            return keys;
        }
        return Collections.emptyList();
    }
}
