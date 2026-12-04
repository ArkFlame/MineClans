package com.arkflame.mineclans.listeners;

import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.StructureGrowEvent;

/**
 * Stops tree and mushroom growth from crossing into a claim that does not belong to the sapling's owner. The
 * event exists only on 1.13 and later, so MineClans registers this listener after probing for the class and never
 * on 1.8 to 1.12. Blocks that stay in the sapling's own cell or in the wilderness keep growing.
 *
 * <p>The {@code protection.yml} switch {@code structure-growth} is read through {@link BooleanSupplier} on every
 * event, so a reload takes effect without re-registering the listener.
 */
public class StructureGrowthListener implements Listener {

    private final Function<Block, UUID> ownerOf;
    private final BooleanSupplier enabled;

    public StructureGrowthListener(Function<Block, UUID> ownerOf, BooleanSupplier enabled) {
        this.ownerOf = ownerOf;
        this.enabled = enabled;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onStructureGrow(StructureGrowEvent event) {
        if (!enabled.getAsBoolean()) {
            return;
        }
        guard(ownerOf, event.getLocation().getBlock(), event.getBlocks());
        if (event.getBlocks().isEmpty()) {
            event.setCancelled(true);
        }
    }

    /**
     * Removes every grown block whose claim owner differs from the origin's owner. A wilderness target is always
     * kept; a claim target is kept only when the origin stands in the same owner's cell.
     *
     * @return how many blocks were removed
     */
    static int guard(Function<Block, UUID> ownerOf, Block origin, List<BlockState> blocks) {
        UUID source = ownerOf.apply(origin);
        int before = blocks.size();
        blocks.removeIf(state -> {
            UUID target = ownerOf.apply(state.getBlock());
            return target != null && !target.equals(source);
        });
        return before - blocks.size();
    }
}
