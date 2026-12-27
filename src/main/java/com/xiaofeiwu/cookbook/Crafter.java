package com.xiaofeiwu.cookbook;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Makes a crafting recipe for the player, from the book. It does nothing a player could not do by hand, and needs
 * nothing on the server: it clicks the slots of the inventory the way the mouse would. A recipe that fits the two by two
 * grid of the inventory is made on the spot. A bigger one needs a crafting table: one within reach is opened and the
 * ingredients are laid out on it, otherwise they are laid out on the next one the player opens. A player who carries
 * Refined Storage's wireless crafting grid gets that opened instead, and the recipe sent to it the way that mod's own
 * recipe transfer does, so that the ingredients come out of the storage network. Client only.
 */
final class Crafter {

    private static final int IDLE = 0, WAITING = 1, TIDYING = 2;
    /** How long the result may take to come back from the server, and how long a recipe waits for a table, in ticks. */
    private static final int PATIENCE = 40, TABLE_PATIENCE = 20 * 60;
    private static final double REACH = 4.5;

    private static int state = IDLE, timer;
    private static Item expected;
    private static RecipeIndex.Grid pending;
    private static int pendingAge, tableSeen = -1, tableTicks;
    private static Component notice;
    private static RecipeIndex.Grid forTerminal;
    private static int terminalAge, terminalSeen = -1, terminalTicks;

    /** Refined Storage, which is only spoken to if it is there: its wireless crafting grid and the menu that opens. */
    private static final String RS_ADDONS = "refinedstorageaddons";
    private static final String[] TERMINALS = {"refinedstorageaddons:wireless_crafting_grid", "refinedstorageaddons:creative_wireless_crafting_grid"};
    private static final String RS_MENU = "com.refinedmods.refinedstorage.container.GridContainerMenu";
    private static Item[] terminals;

    private static Item[] terminals() {
        if (terminals == null) {
            List<Item> found = new ArrayList<>();
            if (net.minecraftforge.fml.ModList.get().isLoaded(RS_ADDONS)) {
                for (String id : TERMINALS) {
                    net.minecraft.resources.ResourceLocation name = new net.minecraft.resources.ResourceLocation(id);
                    if (net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(name)) {
                        found.add(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(name));
                    }
                }
            }
            terminals = found.toArray(new Item[0]);
        }
        return terminals;
    }

    /** True if the player carries a wireless crafting grid: recipes can then be made out of the storage network. */
    static boolean terminal() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || terminals().length == 0) {
            return false;
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            for (Item item : terminals()) {
                if (player.getInventory().getItem(i).is(item)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Has Refined Storage open the wireless crafting grid, as its own key does. */
    private static boolean openTerminal() {
        try {
            Class<?> keys = Class.forName("com.refinedmods.refinedstorage.screen.KeyInputListener");
            keys.getMethod("findAndOpen", Item[].class).invoke(null, (Object) terminals());
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Chef's Codex: could not open the wireless crafting grid", e);
            return false;
        }
    }

    /** Sends the recipe to the open grid as Refined Storage's own recipe transfer does: for each cell, what may lie there. */
    private static boolean sendToTerminal(RecipeIndex.Grid grid) {
        try {
            List<List<ItemStack>> inputs = new ArrayList<>();
            for (List<ItemStack> cell : grid.cells()) {
                List<ItemStack> choices = new ArrayList<>();
                if (cell != null) {
                    for (ItemStack choice : cell) {
                        choices.add(choice.copy());
                    }
                }
                inputs.add(choices);
            }
            Object network = Class.forName("com.refinedmods.refinedstorage.RS").getField("NETWORK_HANDLER").get(null);
            Object message = Class.forName("com.refinedmods.refinedstorage.network.grid.GridTransferMessage").getConstructor(List.class).newInstance(inputs);
            network.getClass().getMethod("sendToServer", Object.class).invoke(network, message);
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Chef's Codex: could not send the recipe to the crafting grid", e);
            return false;
        }
    }

    private Crafter() {
    }

    /** What the book should tell the player about the last thing that happened here; asking clears it. */
    static Component takeNotice() {
        Component n = notice;
        notice = null;
        return n;
    }

    private static boolean[] filled(RecipeIndex.Grid grid) {
        boolean[] out = new boolean[9];
        for (int i = 0; i < 9 && i < grid.cells().size(); i++) {
            out[i] = grid.cells().get(i) != null;
        }
        return out;
    }

    private static boolean plain(RecipeIndex.Grid grid) {
        return grid != null && grid.width() == 3 && grid.height() == 3 && grid.cells().size() == 9;
    }

    /** True if this recipe is made without a crafting table. */
    static boolean small(RecipeIndex.Grid grid) {
        return plain(grid) && CraftPlan.fitsSmall(filled(grid), grid.ordered());
    }

    /** True if the player carries everything the recipe takes. */
    static boolean has(RecipeIndex.Grid grid) {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && plain(grid) && moves(player.inventoryMenu, grid, 3, player) != null;
    }

    static boolean busy() {
        return state != IDLE;
    }

    private static List<Slot> gridSlots(AbstractContainerMenu menu) {
        List<Slot> out = new ArrayList<>();
        for (Slot slot : menu.slots) {
            if (slot.container instanceof CraftingContainer) {
                out.add(slot);
            }
        }
        return out;
    }

    private static List<Slot> stockSlots(AbstractContainerMenu menu, LocalPlayer player) {
        List<Slot> out = new ArrayList<>();
        for (Slot slot : menu.slots) {
            if (slot.container == player.getInventory() && slot.getContainerSlot() < 36) {
                out.add(slot);
            }
        }
        return out;
    }

    private static boolean matches(List<ItemStack> choices, ItemStack stack) {
        for (ItemStack choice : choices) {
            // a choice that is particular about its data (a bottle of water, not any potion) must be met exactly
            if (choice.hasTag() ? ItemStack.isSameItemSameTags(choice, stack) : ItemStack.isSameItem(choice, stack)) {
                return true;
            }
        }
        return false;
    }

    /** The moves for a grid of {@code size} a side, by the slots of the menu; null if it cannot be done. */
    private static List<CraftPlan.Move> moves(AbstractContainerMenu menu, RecipeIndex.Grid grid, int size, LocalPlayer player) {
        int[] targets = CraftPlan.targets(filled(grid), grid.ordered(), size);
        if (targets == null) {
            return null;
        }
        List<Slot> stock = stockSlots(menu, player);
        int[] counts = new int[stock.size()];
        for (int i = 0; i < counts.length; i++) {
            counts[i] = stock.get(i).getItem().getCount();
        }
        return CraftPlan.moves(targets, counts, (cell, s) -> matches(grid.cells().get(cell), stock.get(s).getItem()));
    }

    private static void click(Minecraft mc, AbstractContainerMenu menu, Slot slot, int button, ClickType type) {
        mc.gameMode.handleInventoryMouseClick(menu.containerId, slot.index, button, type, mc.player);
    }

    /** Sends back to the inventory whatever lies on the grid. @return false if something would not go */
    private static boolean clear(Minecraft mc, AbstractContainerMenu menu) {
        boolean empty = true;
        for (Slot slot : gridSlots(menu)) {
            if (slot.hasItem()) {
                click(mc, menu, slot, 0, ClickType.QUICK_MOVE);
                empty &= !slot.hasItem();
            }
        }
        return empty;
    }

    /** Lays the recipe out on the grid of this menu. @return false if it could not be done, and then nothing was moved */
    private static boolean lay(Minecraft mc, AbstractContainerMenu menu, RecipeIndex.Grid grid) {
        List<Slot> cells = gridSlots(menu);
        int size = cells.size() == 4 ? 2 : cells.size() == 9 ? 3 : 0;
        if (size == 0 || !menu.getCarried().isEmpty() || !clear(mc, menu)) {
            return false;
        }
        List<CraftPlan.Move> moves = moves(menu, grid, size, mc.player);
        if (moves == null) {
            return false;
        }
        List<Slot> stock = stockSlots(menu, mc.player);
        for (CraftPlan.Move move : moves) {
            Slot from = stock.get(move.from());
            click(mc, menu, from, 0, ClickType.PICKUP);                    // take the stack up
            click(mc, menu, cells.get(move.to()), 1, ClickType.PICKUP);    // put one down on the grid
            if (!menu.getCarried().isEmpty()) {
                click(mc, menu, from, 0, ClickType.PICKUP);                // and the rest back where it was
            }
        }
        return true;
    }

    /** The button in the book: make this recipe, or get it ready on a crafting table. */
    static void craft(RecipeIndex.Grid grid, Item result) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || state != IDLE || !plain(grid)) {
            return;
        }
        boolean has = has(grid);
        if (!(has && small(grid)) && terminal()) {
            // the storage network may hold what the inventory does not: let the grid look
            forTerminal = grid;
            terminalAge = 0;
            terminalSeen = -1;
            mc.setScreen(null);      // whatever Refined Storage has to say about it comes in the chat
            if (!openTerminal()) {
                forTerminal = null;
                player.displayClientMessage(Component.translatable("gui.cookbook.craft_failed"), true);
            }
            return;
        }
        if (!has) {
            notice = Component.translatable("gui.cookbook.craft_short");
            return;
        }
        if (small(grid) && player.containerMenu == player.inventoryMenu) {
            if (!lay(mc, player.inventoryMenu, grid)) {
                notice = Component.translatable("gui.cookbook.craft_failed");
                return;
            }
            expected = result;
            state = WAITING;
            timer = 0;
            return;
        }
        pending = grid;
        pendingAge = 0;
        tableSeen = -1;
        BlockPos table = nearestTable(mc, player);
        if (table == null) {
            notice = Component.translatable("gui.cookbook.craft_no_table");
            return;
        }
        mc.setScreen(null);
        mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(table), Direction.UP, table, false));
    }

    private static BlockPos nearestTable(Minecraft mc, LocalPlayer player) {
        if (mc.level == null || player.isShiftKeyDown()) {
            return null;      // sneaking, a click on a table places the block in hand instead of opening it
        }
        Vec3 eye = player.getEyePosition();
        BlockPos best = null;
        double bestDistance = REACH * REACH;
        BlockPos centre = BlockPos.containing(eye);
        for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-5, -5, -5), centre.offset(5, 5, 5))) {
            if (mc.level.getBlockState(pos).getBlock() instanceof CraftingTableBlock) {
                double d = Vec3.atCenterOf(pos).distanceToSqr(eye);
                if (d < bestDistance) {
                    bestDistance = d;
                    best = pos.immutable();
                }
            }
        }
        return best;
    }

    static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) {
            state = IDLE;
            pending = null;
            forTerminal = null;
            return;
        }
        if (forTerminal != null) {
            terminal(mc, player);
        }
        if (state == WAITING) {
            waiting(mc, player);
        } else if (state == TIDYING && ++timer >= 3) {
            if (player.containerMenu == player.inventoryMenu && player.inventoryMenu.getCarried().isEmpty()) {
                clear(mc, player.inventoryMenu);      // what a recipe leaves behind: a bucket, a knife
            }
            state = IDLE;
        }
        if (pending != null) {
            table(mc, player);
        }
    }

    /** The ingredients lie on the small grid: as soon as the server says what they make, take it. */
    private static void waiting(Minecraft mc, LocalPlayer player) {
        if (player.containerMenu != player.inventoryMenu) {
            state = IDLE;
            return;
        }
        Slot out = null;
        for (Slot slot : player.inventoryMenu.slots) {
            if (slot instanceof ResultSlot) {
                out = slot;
            }
        }
        ItemStack made = out == null ? ItemStack.EMPTY : out.getItem();
        if (!made.isEmpty() && made.is(expected)) {
            Component name = ItemNames.of(made);
            int count = made.getCount();
            click(mc, player.inventoryMenu, out, 0, ClickType.QUICK_MOVE);
            notice = out.hasItem() ? Component.translatable("gui.cookbook.craft_full") : Component.translatable("gui.cookbook.craft_done", name, count);
            state = TIDYING;
            timer = 0;
        } else if (++timer > PATIENCE) {
            clear(mc, player.inventoryMenu);
            notice = Component.translatable("gui.cookbook.craft_failed");
            state = IDLE;
        }
    }

    /** A recipe waits for the wireless crafting grid to open: once it has, and has settled, send it. */
    private static void terminal(Minecraft mc, LocalPlayer player) {
        if (++terminalAge > 100) {
            forTerminal = null;      // it did not open: out of range, no power, not linked
            return;
        }
        AbstractContainerMenu menu = player.containerMenu;
        if (!menu.getClass().getName().equals(RS_MENU) || !(mc.screen instanceof AbstractContainerScreen<?>)) {
            terminalSeen = -1;
            return;
        }
        if (terminalSeen != menu.containerId) {
            terminalSeen = menu.containerId;
            terminalTicks = 0;
        }
        if (++terminalTicks < 3) {
            return;
        }
        RecipeIndex.Grid grid = forTerminal;
        forTerminal = null;
        if (!sendToTerminal(grid)) {
            player.displayClientMessage(Component.translatable("gui.cookbook.craft_failed"), true);
        }
    }

    /** A recipe waits for a crafting table: once one is open and has settled, lay it out. */
    private static void table(Minecraft mc, LocalPlayer player) {
        if (++pendingAge > TABLE_PATIENCE) {
            pending = null;
            return;
        }
        if (!(player.containerMenu instanceof CraftingMenu menu) || !(mc.screen instanceof AbstractContainerScreen<?>)) {
            tableSeen = -1;
            return;
        }
        if (tableSeen != menu.containerId) {
            tableSeen = menu.containerId;
            tableTicks = 0;
        }
        if (++tableTicks < 3) {
            return;      // the server is still telling what is in it
        }
        RecipeIndex.Grid grid = pending;
        pending = null;
        if (!lay(mc, menu, grid)) {
            player.displayClientMessage(Component.translatable("gui.cookbook.craft_failed"), true);
        }
    }
}
