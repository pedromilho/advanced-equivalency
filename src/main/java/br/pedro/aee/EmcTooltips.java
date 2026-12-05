package br.pedro.aee;

import com.hypixel.hytale.codec.ExtraInfo;
import com.hypixel.hytale.protocol.InventorySection;
import com.hypixel.hytale.protocol.FormattedMessage;
import com.hypixel.hytale.protocol.ItemBase;
import com.hypixel.hytale.protocol.ItemTranslationProperties;
import com.hypixel.hytale.protocol.ItemWithAllMetadata;
import com.hypixel.hytale.protocol.Packet;
import com.hypixel.hytale.protocol.UpdateType;
import com.hypixel.hytale.protocol.packets.assets.UpdateItems;
import com.hypixel.hytale.protocol.packets.assets.UpdateTranslations;
import com.hypixel.hytale.protocol.packets.inventory.UpdatePlayerInventory;
import com.hypixel.hytale.protocol.packets.window.OpenWindow;
import com.hypixel.hytale.protocol.packets.window.UpdateWindow;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;
import com.hypixel.hytale.server.core.asset.type.item.config.metadata.ItemDisplayMetadata;
import java.util.HashMap;
import java.util.function.Supplier;
import org.bson.BsonDocument;
import org.bson.BsonInvalidOperationException;
import org.bson.json.JsonParseException;

/** Adds EMC to item and stack descriptions sent to the client. */
final class EmcTooltips {
    private static final String DESCRIPTION_PREFIX = "server.aee.emcDescription.";
    private static final String EMC_COLOR = "#FFD700";
    private final Supplier<EmcValues> prices;

    EmcTooltips(Supplier<EmcValues> prices) {
        this.prices = prices;
    }

    static String lines(long unit, int quantity) {
        return "EMC: " + unit + stackLine(unit, quantity);
    }

    private static String stackLine(long unit, int quantity) {
        return unit > 0 && quantity > 1 ? "\nStack EMC: " + EmcValues.stackTotal(unit, quantity) : "";
    }

    void decorate(Packet packet) {
        var values = prices.get();
        switch (packet) {
            case UpdateItems update -> decorateItems(update);
            case UpdateTranslations update -> decorateTranslations(update, values);
            case UpdatePlayerInventory update -> {
                update.storage = decorateSection(update.storage, values);
                update.hotbar = decorateSection(update.hotbar, values);
                update.armor = decorateSection(update.armor, values);
                update.tools = decorateSection(update.tools, values);
                update.utility = decorateSection(update.utility, values);
                update.backpack = decorateSection(update.backpack, values);
                update.abilitySlots = decorateSection(update.abilitySlots, values);
                update.runeBag = decorateSection(update.runeBag, values);
            }
            case OpenWindow window -> window.inventory = decorateSection(window.inventory, values);
            case UpdateWindow window -> window.inventory = decorateSection(window.inventory, values);
            default -> { }
        }
    }

    private static void decorateItems(UpdateItems update) {
        if (update.items == null || update.items.isEmpty()) return;
        var copies = new HashMap<String, ItemBase>(update.items.size());
        update.items.forEach((id, item) -> {
            String key = DESCRIPTION_PREFIX + id;
            var original = item.translationProperties;
            if (original != null && key.equals(original.description)) {
                copies.put(id, item);
                return;
            }
            // Item.toPacket() can return the same definition to other server code.
            var copy = new ItemBase(item);
            copy.translationProperties = original == null
                ? new ItemTranslationProperties() : new ItemTranslationProperties(original);
            if (copy.translationProperties.name == null) {
                var asset = Item.getAssetMap().getAsset(id);
                if (asset != null) copy.translationProperties.name = asset.getTranslationKey();
            }
            copy.translationProperties.description = key;
            copies.put(id, copy);
        });
        update.items = copies;
    }

    private static void decorateTranslations(UpdateTranslations update, EmcValues values) {
        if (update.translations == null || update.type == UpdateType.Remove) return;
        var originals = update.translations;
        var copies = new HashMap<>(originals);
        for (Item item : Item.getAssetMap().getAssetMap().values()) {
            String description = originals.get(item.getDescriptionTranslationKey());
            if (update.type != UpdateType.Init && description == null) continue;
            String emc = "<color is=\"" + EMC_COLOR + "\">" + lines(values.get(item.getId()), 1) + "</color>";
            copies.put(DESCRIPTION_PREFIX + item.getId(),
                description == null || description.isBlank() ? emc : description + "\n\n" + emc);
        }
        update.translations = copies;
    }

    private static InventorySection decorateSection(InventorySection section, EmcValues values) {
        if (section == null || section.items == null) return section;
        HashMap<Integer, ItemWithAllMetadata> copies = null;
        for (var entry : section.items.entrySet()) {
            var original = entry.getValue();
            var copy = decorateStackDescription(original, values);
            if (copy == original) continue;
            if (copies == null) copies = new HashMap<>(section.items);
            copies.put(entry.getKey(), copy);
        }
        return copies == null ? section : new InventorySection(copies, section.capacity);
    }

    private static ItemWithAllMetadata decorateStackDescription(ItemWithAllMetadata original, EmcValues values) {
        if (original == null || original.itemId == null) return original;
        long unit = values.get(original.itemId);
        String totalLine = stackLine(unit, original.quantity);
        if (totalLine.isEmpty() && (original.metadata == null
            || !original.metadata.contains("\"" + ItemDisplayMetadata.KEY + "\""))) return original;
        try {
            var metadata = original.metadata == null || original.metadata.isBlank()
                ? new BsonDocument() : BsonDocument.parse(original.metadata);
            var display = metadata.getDocument(ItemDisplayMetadata.KEY, null);
            var extra = new ExtraInfo();
            var description = display != null && display.containsKey("Description")
                ? Message.CODEC.decode(display.get("Description"), extra) : null;
            if (description == null && totalLine.isEmpty()) return original;
            if (display == null) {
                display = new BsonDocument();
                metadata.put(ItemDisplayMetadata.KEY, display);
            }

            String descriptionKey = DESCRIPTION_PREFIX + original.itemId;
            if (description == null) description = Message.translation(descriptionKey);
            var formatted = description.getFormattedMessage();
            var children = formatted.children;
            var tail = children == null || children.length == 0 ? null : children[children.length - 1];
            boolean generated = descriptionKey.equals(formatted.messageId)
                || children != null && children.length == 2 && descriptionKey.equals(children[0].messageId);
            String suffix = generated ? totalLine : "\n\n" + lines(unit, original.quantity);
            if (suffix.isEmpty()) {
                display.remove("Description");
                if (display.isEmpty()) metadata.remove(ItemDisplayMetadata.KEY);
            } else {
                var emc = Message.raw(suffix).color(EMC_COLOR);
                if (isEmcSuffix(tail)) {
                    if (suffix.equals(tail.rawText)) return original;
                    var updated = new FormattedMessage(formatted);
                    updated.children = children.clone();
                    updated.children[children.length - 1] = emc.getFormattedMessage();
                    description = new Message(updated);
                } else {
                    description = Message.join(description, emc);
                }
                display.put("Description", Message.CODEC.encode(description, extra));
            }
            var copy = new ItemWithAllMetadata(original);
            copy.metadata = metadata.isEmpty() ? null : metadata.toJson();
            return copy;
        } catch (JsonParseException | BsonInvalidOperationException invalid) {
            return original;
        }
    }

    private static boolean isEmcSuffix(FormattedMessage tail) {
        return tail != null && EMC_COLOR.equals(tail.color) && tail.rawText != null
            && (tail.rawText.startsWith("\n\nEMC: ") || tail.rawText.startsWith("\nStack EMC: "));
    }
}
