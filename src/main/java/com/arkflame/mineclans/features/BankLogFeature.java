package com.arkflame.mineclans.features;

import java.util.List;
import java.util.UUID;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.providers.daos.sql.BankLogDAO;
import com.arkflame.mineclans.utils.DurationFormat;
import com.arkflame.mineclans.utils.NumberUtil;

/** Paginated deposit and withdraw history for the clan bank: /f banklog [page]. */
public final class BankLogFeature extends FeatureCommand {
    static final int PAGE_SIZE = 8;

    public BankLogFeature(MineClans plugin) {
        super(plugin, "banklog", "banklog");
    }

    /** Pages needed for {@code entries} rows. An empty log still has one (empty) page. */
    static int totalPages(int entries) {
        int full = entries / PAGE_SIZE;
        int pages = full + (entries % PAGE_SIZE == 0 ? 0 : 1);
        return Math.max(1, pages);
    }

    /** Brings a requested 1-based page into [1, totalPages]. */
    static int clampPage(int requested, int totalPages) {
        return Math.max(1, Math.min(requested, totalPages));
    }

    /** Zero-based row offset of a 1-based page, after clamping. */
    static int offset(int requested, int totalPages) {
        return (clampPage(requested, totalPages) - 1) * PAGE_SIZE;
    }

    /** Parses a user-typed page number. Returns -1 for anything that is not a whole number of at least 1. */
    static int parsePage(String text) {
        try {
            int page = Integer.parseInt(text.trim());
            return page >= 1 ? page : -1;
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    @Override
    public void execute(Player player, String[] args) {
        if (!player.hasPermission("mineclans.banklog")) {
            send(player, "no-permission");
            return;
        }
        if (args.length > 1) {
            send(player, "banklog.usage");
            return;
        }
        int requested = 1;
        if (args.length == 1) {
            requested = parsePage(args[0]);
            if (requested < 1) {
                send(player, "banklog.usage");
                return;
            }
        }
        Faction own = faction(player, false);
        if (own == null) {
            return;
        }
        UUID id = own.getId();
        int wanted = requested;
        query(player, () -> {
            BankLogDAO dao = plugin.getDatabaseProvider().getBankLogDAO();
            int pages = totalPages(dao.count(id));
            int page = clampPage(wanted, pages);
            return new PageView(page, pages, dao.page(id, PAGE_SIZE, offset(page, pages)));
        }, view -> {
            if (!stillMember(player, id)) {
                return;
            }
            if (view.entries.isEmpty()) {
                send(player, "banklog.empty");
                return;
            }
            send(player, "banklog.header", "%page%", Integer.toString(view.page),
                    "%pages%", Integer.toString(view.pages));
            long now = System.currentTimeMillis();
            for (BankLogDAO.Entry entry : view.entries) {
                String action = plugin.getMessages().getText("features.banklog." + entry.action);
                send(player, "banklog.line", "%player%", entry.playerName, "%action%", action,
                        "%amount%", NumberUtil.formatBalance(entry.amount),
                        "%time%", DurationFormat.compactAge(now - entry.createdAt));
            }
        });
    }

    private boolean stillMember(Player player, UUID id) {
        FactionPlayer current = member(player);
        Faction faction = current == null ? null : current.getFaction();
        return faction != null && id.equals(faction.getId());
    }

    private static final class PageView {
        final int page;
        final int pages;
        final List<BankLogDAO.Entry> entries;

        PageView(int page, int pages, List<BankLogDAO.Entry> entries) {
            this.page = page;
            this.pages = pages;
            this.entries = entries;
        }
    }
}
