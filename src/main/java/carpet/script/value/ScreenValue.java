package carpet.script.value;

import carpet.script.CarpetScriptHost;
import carpet.script.CarpetScriptServer;
import carpet.script.Context;
import carpet.script.exception.IntegrityException;
import carpet.script.exception.InternalExpressionException;
import carpet.script.exception.ThrowStatement;
import carpet.script.exception.Throwables;
import carpet.script.external.Vanilla;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jspecify.annotations.Nullable;

import java.util.*;

import static net.minecraft.world.inventory.MenuType.*;

public class ScreenValue extends Value {
    private AbstractContainerMenu screenHandler;
    private ScreenHandlerInventory inventory;

    private final Component name;
    private final String typestring;
    private final FunctionValue callback;
    private final String hostname;
    private final ServerPlayer player;
    private final CarpetScriptServer scriptServer;

    public static Map<String, ScarpetScreenHandlerFactory> screenHandlerFactories;

    static {
        screenHandlerFactories = new HashMap<>();
        screenHandlerFactories.put("anvil", AnvilMenu::new);
        screenHandlerFactories.put("beacon", BeaconMenu::new);
        screenHandlerFactories.put("blast_furnace", BlastFurnaceMenu::new);
        screenHandlerFactories.put("brewing_stand", (syncId, playerInventory) -> new BrewingStandMenu(syncId, playerInventory, new SimpleContainer(5), new SimpleContainerData(2)));
        screenHandlerFactories.put("cartography_table", CartographyTableMenu::new);
        screenHandlerFactories.put("crafting", CraftingMenu::new);
        screenHandlerFactories.put("enchantment", EnchantmentMenu::new);
        screenHandlerFactories.put("furnace", FurnaceMenu::new);
        screenHandlerFactories.put("generic_3x3", ((syncId, playerInventory) -> new ChestMenu(GENERIC_3x3, syncId, playerInventory, new SimpleContainer(9), 1)));
        screenHandlerFactories.put("generic_9x1", ((syncId, playerInventory) -> new ChestMenu(GENERIC_9x1, syncId, playerInventory, new SimpleContainer(9), 1)));
        screenHandlerFactories.put("generic_9x2", ((syncId, playerInventory) -> new ChestMenu(GENERIC_9x2, syncId, playerInventory, new SimpleContainer(9 * 2), 2)));
        screenHandlerFactories.put("generic_9x3", ((syncId, playerInventory) -> new ChestMenu(GENERIC_9x3, syncId, playerInventory, new SimpleContainer(9 * 3), 3)));
        screenHandlerFactories.put("generic_9x4", ((syncId, playerInventory) -> new ChestMenu(GENERIC_9x4, syncId, playerInventory, new SimpleContainer(9 * 4), 4)));
        screenHandlerFactories.put("generic_9x5", ((syncId, playerInventory) -> new ChestMenu(GENERIC_9x5, syncId, playerInventory, new SimpleContainer(9 * 5), 5)));
        screenHandlerFactories.put("generic_9x6", ((syncId, playerInventory) -> new ChestMenu(GENERIC_9x6, syncId, playerInventory, new SimpleContainer(9 * 6), 6)));
        screenHandlerFactories.put("grindstone", GrindstoneMenu::new);
        screenHandlerFactories.put("hopper", HopperMenu::new);
        screenHandlerFactories.put("lectern", (syncId, playerInventory) -> new LecternMenu(syncId, new SimpleContainer(1), new SimpleContainerData(1)));
        screenHandlerFactories.put("loom", LoomMenu::new);
        screenHandlerFactories.put("merchant", MerchantMenu::new);
        screenHandlerFactories.put("shulker_box", (syncId, playerInventory) -> new ShulkerBoxMenu(syncId, playerInventory, new SimpleContainer(9 * 3)));
        screenHandlerFactories.put("smithing", SmithingMenu::new);
        screenHandlerFactories.put("smoker", SmokerMenu::new);
        screenHandlerFactories.put("stonecutter", StonecutterMenu::new);
    }


    protected interface ScarpetScreenHandlerFactory {
        AbstractContainerMenu create(int syncId, Inventory playerInventory);
    }

    public ScreenValue(ServerPlayer player, String type, Component name, @Nullable FunctionValue callback, Context c) {
        this.name = name;
        this.typestring = type.toLowerCase();
        this.callback = callback;
        this.hostname = c.host.getName();
        this.scriptServer = (CarpetScriptServer) c.host.scriptServer();
        this.player = player;
        MenuProvider factory = this.createScreenHandlerFactory();
        if (factory == null) {
            throw new ThrowStatement(type, Throwables.UNKNOWN_SCREEN);
        }
        this.openScreen(factory);
        this.inventory = new ScreenHandlerInventory(this.screenHandler);
    }

    private MenuProvider createScreenHandlerFactory() {
        if (!screenHandlerFactories.containsKey(this.typestring)) {
            return null;
        }

        return new SimpleMenuProvider((i, playerInventory, playerEntity) -> {
            AbstractContainerMenu screen = screenHandlerFactories.get(ScreenValue.this.typestring).create(i, playerInventory);
            ScreenValue.this.addListenerCallback(screen);
            ScreenValue.this.screenHandler = screen;
            return screen;
        }, this.name);
    }

    private void openScreen(MenuProvider factory) {
        if (this.player == null) {
            return;
        }
        OptionalInt optionalSyncId = this.player.openMenu(factory);
        if (optionalSyncId.isPresent() && this.player.containerMenu.containerId == optionalSyncId.getAsInt()) {
            this.screenHandler = this.player.containerMenu;
        }
    }

    public void close() {
        if (this.player.containerMenu != this.player.inventoryMenu) {
            //prevent recursion when closing screen in closing screen callback by doing this before triggering event
            this.inventory = null;
            this.player.containerMenu = this.player.inventoryMenu;
            this.player.closeContainer();
            this.screenHandler = null;
        }
    }

    public boolean isOpen() {
        if (this.screenHandler == null) {
            return false;
        }
        if (this.player.containerMenu.containerId == this.screenHandler.containerId) {
            return true;
        }
        this.screenHandler = null;
        return false;
    }


    private boolean callListener(ServerPlayer player, String action, Map<Value, Value> data) {
        Value playerValue = EntityValue.of(player);
        Value actionValue = StringValue.of(action);
        Value dataValue = MapValue.wrap(data);
        List<Value> args = Arrays.asList(this, playerValue, actionValue, dataValue);
        CarpetScriptHost appHost = this.scriptServer.getAppHostByName(this.hostname);
        if (appHost == null) {
            this.close();
            this.screenHandler = null;
            return false;
        }
        PermissionSet runPermissionLevel = Vanilla.MinecraftServer_getRunPermissionLevel(player.level().getServer());
        CommandSourceStack source = player.createCommandSourceStack().withPermission(runPermissionLevel);
        CarpetScriptHost executingHost = appHost.retrieveForExecution(source, player);
        try {
            Value cancelValue = executingHost.callUDF(source, this.callback, args);
            return cancelValue.getString().equals("cancel");
        } catch (NullPointerException | IntegrityException error) {
            CarpetScriptServer.LOG.error("Got exception when running screen event call ", error);
            return false;
        }
    }

    private void addListenerCallback(AbstractContainerMenu screenHandler) {
        if (this.callback == null) {
            return;
        }

        screenHandler.addSlotListener(new ScarpetScreenHandlerListener() {
            @Override
            public boolean onSlotClick(ServerPlayer player, ContainerInput actionType, int slot, int button) {
                Map<Value, Value> data = new HashMap<>();
                data.put(StringValue.of("slot"), slot == AbstractContainerMenu.SLOT_CLICKED_OUTSIDE ? NULL : NumericValue.of(slot));
                if (actionType == ContainerInput.QUICK_CRAFT) {
                    data.put(StringValue.of("quick_craft_stage"), NumericValue.of(AbstractContainerMenu.getQuickcraftHeader(button)));
                    button = AbstractContainerMenu.getQuickcraftType(button);
                }
                data.put(StringValue.of("button"), NumericValue.of(button));
                return ScreenValue.this.callListener(player, actionTypeToString(actionType), data);
            }

            @Override
            public boolean onButtonClick(ServerPlayer player, int button) {
                Map<Value, Value> data = new HashMap<>();
                data.put(StringValue.of("button"), NumericValue.of(button));
                return ScreenValue.this.callListener(player, "button", data);
            }

            @Override
            public void onClose(ServerPlayer player) {
                Map<Value, Value> data = new HashMap<>();
                ScreenValue.this.callListener(player, "close", data);
            }

            @Override
            public boolean onSelectRecipe(ServerPlayer player, RecipeHolder<?> recipe, boolean craftAll) {
                Map<Value, Value> data = new HashMap<>();
                data.put(StringValue.of("recipe"), ValueConversions.of(recipe.id()));
                data.put(StringValue.of("craft_all"), BooleanValue.of(craftAll));
                return ScreenValue.this.callListener(player, "select_recipe", data);
            }

            @Override
            public void slotChanged(AbstractContainerMenu handler, int slotId, ItemStack stack) {
                Map<Value, Value> data = new HashMap<>();
                data.put(StringValue.of("slot"), NumericValue.of(slotId));
                data.put(StringValue.of("stack"), ValueConversions.of(stack, ScreenValue.this.player.level().registryAccess()));
                ScreenValue.this.callListener(ScreenValue.this.player, "slot_update", data);
            }

            @Override
            public void dataChanged(AbstractContainerMenu handler, int property, int value) {
            }
        });
    }

    private DataSlot getPropertyForType(Class<? extends AbstractContainerMenu> screenHandlerClass, String requiredType, int propertyIndex, String propertyName) {
        if (screenHandlerClass.isInstance(this.screenHandler)) {
            return Vanilla.AbstractContainerMenu_getDataSlot(this.screenHandler, propertyIndex);
        }
        if (!this.isOpen()) {
            throw new InternalExpressionException("Screen property cannot be accessed, because the screen is already closed");
        }
        throw new InternalExpressionException("Screen property " + propertyName + " expected a " + requiredType + " screen.");
    }

    private DataSlot getProperty(String propertyName) {
        return switch (propertyName) {
            case "fuel_progress" -> this.getPropertyForType(AbstractFurnaceMenu.class, "furnace", 0, propertyName);
            case "max_fuel_progress" -> this.getPropertyForType(AbstractFurnaceMenu.class, "furnace", 1, propertyName);
            case "cook_progress" -> this.getPropertyForType(AbstractFurnaceMenu.class, "furnace", 2, propertyName);
            case "max_cook_progress" -> this.getPropertyForType(AbstractFurnaceMenu.class, "furnace", 3, propertyName);
            case "level_cost" -> this.getPropertyForType(AnvilMenu.class, "anvil", 0, propertyName);
            case "page" -> this.getPropertyForType(LecternMenu.class, "lectern", 0, propertyName);
            case "beacon_level" -> this.getPropertyForType(BeaconMenu.class, "beacon", 0, propertyName);
            case "primary_effect" -> this.getPropertyForType(BeaconMenu.class, "beacon", 1, propertyName);
            case "secondary_effect" -> this.getPropertyForType(BeaconMenu.class, "beacon", 2, propertyName);
            case "brew_time" -> this.getPropertyForType(BrewingStandMenu.class, "brewing_stand", 0, propertyName);
            case "brewing_fuel" -> this.getPropertyForType(BrewingStandMenu.class, "brewing_stand", 1, propertyName);
            case "enchantment_power_1" ->
                    this.getPropertyForType(EnchantmentMenu.class, "enchantment", 0, propertyName);
            case "enchantment_power_2" ->
                    this.getPropertyForType(EnchantmentMenu.class, "enchantment", 1, propertyName);
            case "enchantment_power_3" ->
                    this.getPropertyForType(EnchantmentMenu.class, "enchantment", 2, propertyName);
            case "enchantment_seed" -> this.getPropertyForType(EnchantmentMenu.class, "enchantment", 3, propertyName);
            case "enchantment_id_1" -> this.getPropertyForType(EnchantmentMenu.class, "enchantment", 4, propertyName);
            case "enchantment_id_2" -> this.getPropertyForType(EnchantmentMenu.class, "enchantment", 5, propertyName);
            case "enchantment_id_3" -> this.getPropertyForType(EnchantmentMenu.class, "enchantment", 6, propertyName);
            case "enchantment_level_1" ->
                    this.getPropertyForType(EnchantmentMenu.class, "enchantment", 7, propertyName);
            case "enchantment_level_2" ->
                    this.getPropertyForType(EnchantmentMenu.class, "enchantment", 8, propertyName);
            case "enchantment_level_3" ->
                    this.getPropertyForType(EnchantmentMenu.class, "enchantment", 9, propertyName);
            case "banner_pattern" -> this.getPropertyForType(LoomMenu.class, "loom", 0, propertyName);
            case "stonecutter_recipe" -> this.getPropertyForType(StonecutterMenu.class, "stonecutter", 0, propertyName);
            default -> throw new InternalExpressionException("Invalid screen property: " + propertyName);
        };

    }

    public Value queryProperty(String propertyName) {
        if (propertyName.equals("name")) {
            return FormattedTextValue.of(this.name);
        }
        if (propertyName.equals("open")) {
            return BooleanValue.of(this.isOpen());
        }
        DataSlot property = this.getProperty(propertyName);
        return NumericValue.of(property.get());
    }

    public Value modifyProperty(String propertyName, List<Value> lv) {
        DataSlot property = this.getProperty(propertyName);
        int intValue = NumericValue.asNumber(lv.getFirst()).getInt();
        property.set(intValue);
        this.screenHandler.broadcastChanges();
        return TRUE;
    }

    public ServerPlayer getPlayer() {
        return this.player;
    }

    public Container getInventory() {
        return this.inventory;
    }

    @Override
    public String getString() {
        return this.typestring + "_screen";
    }

    @Override
    public boolean getBoolean() {
        return this.isOpen();
    }

    @Override
    public String getTypeString() {
        return "screen";
    }

    @Override
    public Tag toTag(boolean force, RegistryAccess regs) {
        if (this.screenHandler == null) {
            return NULL.toTag(true, regs);
        }

        ListTag nbtList = new ListTag();
        for (int i = 0; i < this.screenHandler.slots.size(); i++) {
            ItemStack itemStack = this.screenHandler.getSlot(i).getItem();
            if (itemStack.isEmpty()) {
                nbtList.add(new CompoundTag());
            } else {
                nbtList.add(ItemStack.CODEC.encodeStart(regs.createSerializationContext(NbtOps.INSTANCE), itemStack).getOrThrow(InternalExpressionException::new));
            }
        }
        return nbtList;
    }


    public interface ScarpetScreenHandlerListener extends ContainerListener {
        boolean onSlotClick(ServerPlayer player, ContainerInput actionType, int slot, int button);

        boolean onButtonClick(ServerPlayer player, int button);

        void onClose(ServerPlayer player);

        boolean onSelectRecipe(ServerPlayer player, RecipeHolder<?> recipe, boolean craftAll);
    }

    public static class ScreenHandlerInventory implements Container {
        protected AbstractContainerMenu screenHandler;

        public ScreenHandlerInventory(AbstractContainerMenu screenHandler) {
            this.screenHandler = screenHandler;
        }

        @Override
        public int getContainerSize() {
            return this.screenHandler.slots.size() + 1;
        }

        @Override
        public boolean isEmpty() {
            for (Slot slot : this.screenHandler.slots) {
                if (slot.hasItem() && !slot.getItem().isEmpty()) {
                    return false;
                }
            }
            return this.screenHandler.getCarried().isEmpty();
        }

        @Override
        public ItemStack getItem(int slot) {
            if (slot == this.getContainerSize() - 1) {
                return this.screenHandler.getCarried();
            }
            return slot >= -1 && slot < this.getContainerSize() ? this.screenHandler.slots.get(slot).getItem() : ItemStack.EMPTY;
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            ItemStack itemStack;
            if (slot == this.getContainerSize() - 1) {
                itemStack = this.screenHandler.getCarried().split(amount);
            } else {
                itemStack = splitStack(this.screenHandler.slots, slot, amount);
            }
            if (!itemStack.isEmpty()) {
                this.setChanged();
            }
            return itemStack;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            ItemStack itemStack;
            if (slot == this.getContainerSize() - 1) {
                itemStack = this.screenHandler.getCarried();
            } else {
                itemStack = this.screenHandler.slots.get(slot).getItem();
            }
            if (itemStack.isEmpty()) {
                return ItemStack.EMPTY;
            } else {
                if (slot == this.getContainerSize() - 1) {
                    this.screenHandler.setCarried(ItemStack.EMPTY);
                } else {
                    this.screenHandler.slots.get(slot).set(ItemStack.EMPTY);
                }
                return itemStack;
            }
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            if (slot == this.getContainerSize() - 1) {
                this.screenHandler.setCarried(stack);
            } else {
                this.screenHandler.slots.get(slot).set(stack);
            }
            if (!stack.isEmpty() && stack.getCount() > this.getMaxStackSize()) {
                stack.setCount(this.getMaxStackSize());
            }

            this.setChanged();
        }

        @Override
        public void setChanged() {
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }

        @Override
        public void clearContent() {
            for (Slot slot : this.screenHandler.slots) {
                slot.set(ItemStack.EMPTY);
            }
            this.screenHandler.setCarried(ItemStack.EMPTY);
            this.setChanged();
        }


        public static ItemStack splitStack(List<Slot> slots, int slot, int amount) {
            return slot >= 0 && slot < slots.size() && !slots.get(slot).getItem().isEmpty() && amount > 0 ? slots.get(slot).getItem().split(amount) : ItemStack.EMPTY;
        }
    }

    private static String actionTypeToString(ContainerInput actionType) {
        return switch (actionType) {
            case PICKUP -> "pickup";
            case QUICK_MOVE -> "quick_move";
            case SWAP -> "swap";
            case CLONE -> "clone";
            case THROW -> "throw";
            case QUICK_CRAFT -> "quick_craft";
            case PICKUP_ALL -> "pickup_all";
        };
    }
}
