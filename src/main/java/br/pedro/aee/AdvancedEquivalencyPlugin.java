package br.pedro.aee;

import com.hypixel.hytale.component.ComponentAccessor;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.protocol.BlockPosition;
import com.hypixel.hytale.protocol.Packet;
import com.hypixel.hytale.protocol.SmartMoveType;
import com.hypixel.hytale.protocol.packets.inventory.SmartMoveItemStack;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.io.ServerManager;
import com.hypixel.hytale.server.core.io.adapter.PacketAdapters;
import com.hypixel.hytale.server.core.io.adapter.PacketFilter;
import com.hypixel.hytale.server.core.io.adapter.PacketWatcher;
import com.hypixel.hytale.server.core.io.adapter.PlayerPacketFilter;
import com.hypixel.hytale.server.core.io.handlers.game.GamePacketHandler;
import com.hypixel.hytale.server.core.io.handlers.game.InventoryPacketHandler;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.i18n.I18nModule;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.Interaction;
import com.hypixel.hytale.server.core.permissions.PermissionsModule;
import com.hypixel.hytale.server.core.permissions.provider.HytalePermissionsProvider;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;

public final class AdvancedEquivalencyPlugin extends JavaPlugin {
    static final String TABLE = "AEE_Transmutation_Table";
    static final String TABLET = "AEE_Transmutation_Tablet";
    private ComponentType<EntityStore, AlchemyKnowledge> knowledgeType;
    private ComponentType<ChunkStore, EnergyCondenser> condenserType;
    private volatile EmcConfiguration configuration;
    private PacketFilter quickMovePackets;
    private PacketFilter tooltipPackets;

    public AdvancedEquivalencyPlugin(JavaPluginInit init) {
        super(init);
    }

    @Override
    protected void setup() {
        importLegacySettings();
        PermissionsModule.registerPermission(EmcPermissions.MODIFY);
        PermissionsModule.registerPermission(EmcPermissions.READONLY);
        PermissionsModule.registerPermission(EmcPermissions.MANAGE);
        var permissions = new EmcPermissions(getDataDirectory().resolve("commands.properties"),
            warning -> getLogger().atWarning().log(warning));
        getCommandRegistry().registerCommand(new EmcEditorCommand(this, permissions));
        knowledgeType = getEntityStoreRegistry()
            .registerComponent(AlchemyKnowledge.class, "AEE_AlchemyKnowledge", AlchemyKnowledge.CODEC);
        getCodecRegistry(Interaction.CODEC).register("AEE_OpenAlchemicalChest",
            OpenAlchemicalChest.class, OpenAlchemicalChest.codec(this));
        getCodecRegistry(Interaction.CODEC).register("AEE_OpenTransmutationTable",
            OpenTransmutationTable.class, OpenTransmutationTable.codec(this));
        getCodecRegistry(Interaction.CODEC).register("AEE_OpenTransmutationTablet",
            OpenTransmutationTablet.class, OpenTransmutationTablet.codec(this));
        var chunks = getChunkStoreRegistry();
        condenserType = chunks.registerComponent(EnergyCondenser.class, "AEE_EnergyCondenser", EnergyCondenser.CODEC);
        chunks.registerSystem(new EnergyCondenser.Ticking(this, condenserType));
        getCodecRegistry(Interaction.CODEC).register("AEE_OpenEnergyCondenser",
            OpenEnergyCondenser.class, OpenEnergyCondenser.codec(this));
        // Quiche connections can dispatch directly to the game handler, bypassing PacketAdapters.
        ServerManager.get().registerSubPacketHandlers(handler -> () -> {
            if (!(handler instanceof GamePacketHandler game)) return;
            var inventory = game.getSubPacketHandler(InventoryPacketHandler.class);
            if (inventory == null) return;
            game.registerHandler(SmartMoveItemStack.PACKET_ID, packet -> {
                var move = (SmartMoveItemStack) packet;
                var player = game.getPlayerRef();
                if (player != null && !handleQuickMove(player, move)) inventory.handle(move);
            });
        });
    }

    private static boolean handleQuickMove(PlayerRef player, Packet packet) {
        return player != null && packet instanceof SmartMoveItemStack move
            && move.moveType == SmartMoveType.PutInHotbarOrWindow
            && (TransmutationPage.handleSmartMove(player, move.fromSectionId, move.fromSlotId)
                || CondenserPage.handleSmartMove(player, move.fromSectionId, move.fromSlotId));
    }

    private void importLegacySettings() {
        var directory = getDataDirectory();
        var legacyDirectory = directory.resolveSibling("Pedro_AdvancedEquivalentExchange");
        if (Files.notExists(legacyDirectory)) return;
        try {
            Files.createDirectories(directory);
            for (String filename : List.of("emc.properties", "emc-overrides.properties", "commands.properties")) {
                var source = legacyDirectory.resolve(filename);
                var target = directory.resolve(filename);
                if (Files.notExists(source) || Files.exists(target)) continue;
                var staged = Files.createTempFile(directory, "legacy-settings-", ".tmp");
                try {
                    Files.copy(source, staged, StandardCopyOption.REPLACE_EXISTING);
                    Files.move(staged, target);
                } catch (FileAlreadyExistsException ignored) {
                    // Keep any settings already created for the renamed mod.
                } finally {
                    Files.deleteIfExists(staged);
                }
            }
        } catch (IOException error) {
            throw new IllegalStateException("Cannot import alchemy settings from " + legacyDirectory, error);
        }
    }

    @Override
    protected void start() {
        for (var provider : PermissionsModule.get().getProviders()) {
            if (provider instanceof HytalePermissionsProvider builtin) {
                EmcPermissions.migrateLegacyPermissions(builtin);
            }
        }
        try {
            configuration = new EmcConfiguration(getDataDirectory());
            var tooltips = new EmcTooltips(this::emcValues);
            // Netty invokes this before dispatching to a handler another mod may replace.
            quickMovePackets = PacketAdapters.registerInbound((PlayerPacketFilter) AdvancedEquivalencyPlugin::handleQuickMove);
            tooltipPackets = PacketAdapters.registerOutbound((PacketWatcher) (handler, packet) -> tooltips.decorate(packet));
            getLogger().atInfo().log("Loaded %d transmutable item types.", emcValues().size());
        } catch (IOException | IllegalArgumentException error) {
            throw new IllegalStateException("Cannot read EMC configuration at " + getDataDirectory(), error);
        }
    }

    @Override
    protected void shutdown() {
        if (quickMovePackets != null) PacketAdapters.deregisterInbound(quickMovePackets);
        if (tooltipPackets != null) PacketAdapters.deregisterOutbound(tooltipPackets);
    }

    ComponentType<EntityStore, AlchemyKnowledge> knowledgeType() {
        return knowledgeType;
    }

    EmcValues emcValues() {
        var current = configuration;
        return current == null ? EmcValues.EMPTY : current.snapshot().values();
    }

    /** Returns the configured per-item EMC shown in the native tooltip, or zero if none is assigned. */
    public long getItemEmc(String itemId) {
        return itemId == null ? 0 : emcValues().get(itemId);
    }

    /** Returns the configured EMC for the quantity, capped at Long.MAX_VALUE. */
    public long getStackEmc(String itemId, long quantity) {
        return EmcValues.stackTotal(getItemEmc(itemId), quantity);
    }

    Map<String, Long> emcOverrides() {
        return configuration.snapshot().overrides();
    }

    boolean saveEmcOverrides(Map<String, OptionalLong> edits) throws IOException {
        if (!configuration.save(edits)) return false;
        var i18n = I18nModule.get();
        for (var player : Universe.get().getPlayers()) {
            i18n.queueTranslations(player.getPacketHandler(), i18n.resolveLanguage(player.getLanguage()));
            refreshStackTooltips(player);
        }
        TransmutationPage.refreshPrices();
        CondenserPage.refreshPrices();
        return true;
    }

    private static void refreshStackTooltips(PlayerRef playerRef) {
        var ref = playerRef.getReference();
        if (ref == null || !ref.isValid()) return;
        var store = ref.getStore();
        store.getExternalData().getWorld().execute(() -> {
            if (!ref.isValid()) return;
            for (var type : List.of(InventoryComponent.Storage.getComponentType(),
                    InventoryComponent.Hotbar.getComponentType(), InventoryComponent.Armor.getComponentType(),
                    InventoryComponent.Tool.getComponentType(), InventoryComponent.Utility.getComponentType(),
                    InventoryComponent.Backpack.getComponentType(), InventoryComponent.AbilitySlots.getComponentType(),
                    InventoryComponent.RuneBag.getComponentType())) {
                var inventory = store.getComponent(ref, type);
                if (inventory != null) inventory.markDirty();
            }
            var player = store.getComponent(ref, Player.getComponentType());
            if (player == null) return;
            var windows = player.getWindowManager();
            windows.getWindows().forEach(window -> windows.markWindowChanged(window.getId()));
        });
    }

    ComponentType<ChunkStore, EnergyCondenser> condenserType() {
        return condenserType;
    }

    static boolean canAccess(Ref<EntityStore> ref, ComponentAccessor<EntityStore> accessor,
                             World world, BlockPosition target) {
        return canAccess(ref, accessor, world, target, TABLE);
    }

    static boolean canAccessTablet(Ref<EntityStore> ref, ComponentAccessor<EntityStore> accessor, World world) {
        if (!ref.isValid() || ref.getStore().getExternalData().getWorld() != world) return false;
        var inventory = InventoryComponent.getCombined(accessor, ref, InventoryComponent.STORAGE_HOTBAR_BACKPACK);
        return inventory != null && inventory.countItemStacks(stack -> TABLET.equals(stack.getItemId())) > 0;
    }

    static boolean canAccess(Ref<EntityStore> ref, ComponentAccessor<EntityStore> accessor,
                             World world, BlockPosition target, String blockId) {
        if (target == null || !ref.isValid() || ref.getStore().getExternalData().getWorld() != world) return false;
        var transform = accessor.getComponent(ref, TransformComponent.getComponentType());
        if (transform == null || transform.getPosition().distanceSquared(
            target.x + 0.5, target.y + 0.5, target.z + 0.5) > 64) return false;

        var chunks = world.getChunkStore();
        var sectionRef = chunks.getChunkSectionReferenceAtBlock(target.x, target.y, target.z);
        if (sectionRef == null || !sectionRef.isValid()) return false;
        var section = chunks.getStore().getComponent(sectionRef, BlockSection.getComponentType());
        if (section == null) return false;
        var block = BlockType.getAssetMap().getAsset(section.get(target.x, target.y, target.z));
        return block != null && blockId.equals(block.getId());
    }
}
