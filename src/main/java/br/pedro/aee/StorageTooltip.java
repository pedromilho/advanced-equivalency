package br.pedro.aee;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;
import com.hypixel.hytale.server.core.asset.type.item.config.ItemQuality;
import com.hypixel.hytale.server.core.modules.i18n.I18nModule;
import com.hypixel.hytale.server.core.ui.Anchor;
import com.hypixel.hytale.server.core.ui.Value;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;

/** Item details and rarity styles adapted from Advanced Storage. */
final class StorageTooltip {
    private record Content(String name, String id, String quality, String skin, boolean showQuality,
                           String description, String stats, String emc) {}
    private record ScrollContent(String selector, Content item) {}
    private Content mounted;
    private ScrollContent scrollMounted;
    private String geometry="";
    private static final String HOST="#PageTooltipHost ";
    private static final String UI_DOCUMENT = "AdvancedEquivalency/StorageTooltip.ui";
    private static final String EMPTY_TOOLTIP = "\u200B";
    private static final int MAX_DESCRIPTION_LINES = 3;
    private static final int SCROLL_TEXT_WIDTH = (336 - 2 * 20) * 14 / 16;
    private static final int BODY_LINE_HEIGHT=22;
    private static final Pattern FORMATTING_TAG=Pattern.compile("</?(?:i|b|u|color)(?:\\s+[^<>]*)?>",Pattern.CASE_INSENSITIVE);
    private static final Pattern DESCRIPTION_REFERENCE = Pattern.compile("<(item|msg)\\s+([^<>]*?)/\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern REFERENCE_ATTRIBUTE = Pattern.compile(
        "(?:^|\\s)(is|key|displayName)\\s*=\\s*([\"'])(.*?)\\2", Pattern.CASE_INSENSITIVE);
    private boolean visible;
    private void hide(UICommandBuilder commands) {
        if (visible) commands.set(HOST + "#StorageTooltip.Visible", false);
        visible = false;
    }

    void primeScrollable(UICommandBuilder commands, String selector) {
        if (scrollMounted != null && scrollMounted.selector.equals(selector)) scrollMounted = null;
        commands.set(selector + ".TextTooltipStyle", Value.ref(UI_DOCUMENT, "IdleItemTooltip"));
        commands.set(selector + ".TooltipText", EMPTY_TOOLTIP);
    }

    private void hideScrollable(UICommandBuilder commands) {
        if (scrollMounted == null) return;
        String selector = scrollMounted.selector;
        commands.set(selector + ".TextTooltipStyle", Value.ref(UI_DOCUMENT, "IdleItemTooltip"));
        commands.set(selector + ".TooltipTextSpans", Message.raw(EMPTY_TOOLTIP));
        scrollMounted = null;
    }

    void renderScrollable(UICommandBuilder commands, String selector, ItemStack stack, String language, String emc) {
        hide(commands);
        var item = content(stack, language, emc);
        var next = new ScrollContent(selector, item);
        if (next.equals(scrollMounted)) return;
        if (scrollMounted != null && !selector.equals(scrollMounted.selector)) hideScrollable(commands);

        var name = Message.raw(item.name).bold(true);
        var color = quality(stack).getTextColor();
        if (color != null) {
            name.color(new java.awt.Color(Byte.toUnsignedInt(color.red), Byte.toUnsignedInt(color.green),
                Byte.toUnsignedInt(color.blue)));
        }
        var text = Message.join(name);
        if (item.showQuality) text.insert(Message.raw("  •  " + item.quality).color("#c9d2dd"));
        text.insert(Message.raw("\n" + item.id).italic(true).color("#838383"));
        var preview = descriptionPreview(item.description, SCROLL_TEXT_WIDTH);
        if (!preview.isEmpty()) text.insert(Message.raw("\n\n" + String.join("\n", preview)).color("#a1a4ab"));
        if (!item.stats.isBlank()) text.insert(Message.raw("\n\n" + item.stats).color("#bca57a"));
        if (!item.emc.isBlank()) text.insert(Message.raw("\n\n" + item.emc).color("#FFD700"));
        commands.set(selector + ".TextTooltipStyle", Value.ref(UI_DOCUMENT, "ItemTooltip" + item.skin));
        commands.set(selector + ".TooltipTextSpans", text);
        scrollMounted = next;
    }

    private static String translated(String language,String key,String fallback) {
        if(key==null || key.isEmpty()) return fallback;
        String value=I18nModule.get().getMessage(language,key);
        if(value==null) value=I18nModule.get().getMessage("en-US",key);
        return value==null?fallback:value;
    }
    private static String resolveDescription(String language, String text, int remaining) {
        return DESCRIPTION_REFERENCE.matcher(text).replaceAll(match -> Matcher.quoteReplacement(
            resolveReference(language, match.group(1), match.group(2), remaining)));
    }

    private static String resolveReference(String language, String tag, String attributes, int remaining) {
        String itemId = "", messageKey = "", displayName = "";
        var matcher = REFERENCE_ATTRIBUTE.matcher(attributes);
        while (matcher.find()) {
            switch (matcher.group(1).toLowerCase(Locale.ROOT)) {
                case "is" -> itemId = matcher.group(3);
                case "key" -> messageKey = matcher.group(3);
                case "displayname" -> displayName = matcher.group(3);
            }
        }
        if (tag.equalsIgnoreCase("item")) {
            if (!displayName.isBlank()) return displayName;
            if (itemId.isBlank()) return "";
            var reference = Item.getAssetMap().getAsset(itemId);
            String key = reference == null || reference == Item.UNKNOWN
                ? "server.items." + itemId + ".name" : reference.getTranslationKey();
            return translated(language, key, itemId.replace('_', ' '));
        }
        return remaining == 0 || messageKey.isBlank() ? ""
            : resolveDescription(language, translated(language, messageKey, ""), remaining - 1);
    }

    private static ItemQuality quality(ItemStack stack) {
        var quality = ItemQuality.getAssetMap().getAsset(stack.getQualityIndex());
        return quality == null ? ItemQuality.DEFAULT_ITEM_QUALITY : quality;
    }

    private static String number(double value) {return String.format(Locale.US,value==Math.rint(value)?"%.0f":"%.1f",value);}
    private static Content content(ItemStack stack, String language, String emc) {
        var item=stack.getItem();
        var quality=quality(stack);
        String skin=quality.getId();
        if(!Set.of("Common","Debug","Developer","Epic","Junk","Legendary","Rare","Technical","Template","Tool","Uncommon").contains(skin)) skin="Common";
        String description = resolveDescription(language, translated(language, item.getDescriptionTranslationKey(), ""), 6);
        var stats=new ArrayList<String>();
        if(item.getArmor()!=null) stats.add("Defense: "+number(item.getArmor().getBaseDamageResistance()));
        if(item.getWeapon()!=null && item.getWeapon().getBasicDamageBreakdown()!=null)
            for(var damage:item.getWeapon().getBasicDamageBreakdown().entries())
                stats.add(translated(language,damage.labelKey(),"Damage")+": "+number(damage.min())+(damage.min()!=damage.max()?" - "+number(damage.max()):""));
        if(stack.getMaxDurability()>0) stats.add("Durability: "+number(stack.getDurability())+" / "+number(stack.getMaxDurability()));
        return new Content(translated(language,item.getTranslationKey(),stack.getItemId()),"ID: "+stack.getItemId(),
            translated(language,quality.getLocalizationKey(),quality.getId()),skin,quality.isVisibleQualityLabel(),
            description,String.join("\n",stats),emc);
    }
    private static void anchor(UICommandBuilder commands,String selector,int left,int top,int width,int height) {
        var a=new Anchor();a.setLeft(Value.of(left));a.setTop(Value.of(top));a.setWidth(Value.of(width));a.setHeight(Value.of(height));commands.setObject(selector+".Anchor",a);
    }
    static List<String> wrapBody(String text,int width) {
        String plain=FORMATTING_TAG.matcher(text).replaceAll("").strip();
        if(plain.isEmpty()) return List.of();
        var lines=new ArrayList<String>();
        for(String paragraph:plain.split("\\R",-1)) {
            paragraph=paragraph.strip();
            if(paragraph.isEmpty()) {
                lines.add("");
                continue;
            }
            int start=0;
            while(start<paragraph.length()) {
                int end=start;
                int lastSpace=-1;
                int used=0;
                while(end<paragraph.length()) {
                    int glyph=paragraph.codePointAt(end);
                    if(Character.isWhitespace(glyph)) lastSpace=end;
                    int next=used+bodyGlyphWidth(glyph);
                    if(next>width && end>start) break;
                    used=next;
                    end+=Character.charCount(glyph);
                }
                if(end<paragraph.length() && lastSpace>start) end=lastSpace;
                lines.add(paragraph.substring(start,end).stripTrailing());
                start=end;
                while(start<paragraph.length() && Character.isWhitespace(paragraph.codePointAt(start)))
                    start+=Character.charCount(paragraph.codePointAt(start));
            }
        }
        return lines;
    }
    private static int bodyGlyphWidth(int glyph) {
        // Budget generously for the client's proportional 14 px font.
        if(Character.isWhitespace(glyph) || "ilI.,:;!'|`".indexOf(glyph)>=0) return 6;
        if(glyph>127 || "mMwW@%".indexOf(glyph)>=0) return 16;
        return Character.isUpperCase(glyph)?12:10;
    }

    private static List<String> descriptionPreview(String text, int width) {
        var lines = wrapBody(text, width);
        if (lines.size() <= MAX_DESCRIPTION_LINES) return lines;
        var preview = new ArrayList<>(lines.subList(0, MAX_DESCRIPTION_LINES));
        while (preview.size() > 1 && preview.getLast().isEmpty()) preview.removeLast();
        String last = preview.removeLast();
        int used = last.codePoints().map(StorageTooltip::bodyGlyphWidth).sum() + bodyGlyphWidth('…');
        int end = last.length();
        while (used > width && end > 0) {
            int glyph = last.codePointBefore(end);
            used -= bodyGlyphWidth(glyph);
            end -= Character.charCount(glyph);
        }
        preview.add(last.substring(0, end).stripTrailing() + "…");
        return preview;
    }

    void render(UICommandBuilder commands, ItemStack stack, String language,
                int cellX, int cellY, int cellSize, int panelWidth, int panelHeight, String extra) {
        hideScrollable(commands);
        if (ItemStack.isEmpty(stack)) {
            hide(commands);
            return;
        }
        var current = content(stack, language, extra);
        int width=Math.min(480,Math.max(320,Math.max(current.name.length()*10+48,current.id.length()*7+48)));
        var descriptionLines = descriptionPreview(current.description, width - 52);
        var emcLines = wrapBody(current.emc, width - 52);
        var statLines = wrapBody(current.stats, width - 52).stream().limit(Math.max(0, 6 - emcLines.size())).toList();
        int descriptionHeight=descriptionLines.isEmpty()?0:12+descriptionLines.size()*BODY_LINE_HEIGHT;
        int statCount = emcLines.size() + statLines.size();
        int statsHeight = statCount == 0 ? 0 : 17 + statCount * BODY_LINE_HEIGHT;
        int idHeight=18*Math.max(1,(int)Math.ceil(current.id.length()/((width-48)/7.0)));
        int headerHeight=Math.max(24,20*(int)Math.ceil(current.name.length()*9.0/Math.max(100,width-48-(current.showQuality?current.quality.length()*7+5:0))));
        int height=headerHeight+idHeight+45+descriptionHeight+statsHeight;
        int center = cellX + cellSize / 2;
        int left = Math.clamp(center - width / 2, 0, panelWidth - width);
        int above = cellY - height - 8;
        int below = cellY + cellSize + 8;
        boolean pointUp = above < 0 && below + height <= panelHeight;
        int top = pointUp ? below : Math.clamp(above, 0, Math.max(0, panelHeight - height - 8));
        int arrowLeft = Math.clamp(center - left - 16, 12, width - 45);
        String nextGeometry = left + ":" + top + ":" + width + ":" + height + ":" + arrowLeft + ":" + pointUp
            + ":" + headerHeight + ":" + idHeight + ":" + descriptionHeight + ":" + statsHeight;
        boolean moved=!nextGeometry.equals(geometry);
        if(moved) {
            anchor(commands, HOST + "#StorageTooltipCanvas", 0, 0, panelWidth, panelHeight);
            anchor(commands, HOST + "#StorageTooltip", left, top, width, height);
            var arrow = new Anchor();
            arrow.setLeft(Value.of(arrowLeft));
            if (pointUp) arrow.setTop(Value.of(-8));
            else arrow.setBottom(Value.of(-8));
            arrow.setWidth(Value.of(33));
            arrow.setHeight(Value.of(24));
            commands.setObject(HOST + "#StorageTooltipArrow.Anchor", arrow);
            for(var entry:Map.of("#StorageTooltipHeader",headerHeight,"#StorageTooltipId",idHeight,"#StorageTooltipDescriptionGroup",descriptionHeight,"#StorageTooltipStatsGroup",statsHeight).entrySet()) {
                var a=new Anchor();a.setHeight(Value.of(entry.getValue()));commands.setObject(HOST+entry.getKey()+".Anchor",a);
            }
            geometry=nextGeometry;
        }
        boolean contentChanged=!current.equals(mounted);
        if(moved || contentChanged) {
            commands.set(HOST+"#StorageTooltipArrow.Background",Value.ref(UI_DOCUMENT,(pointUp?"ArrowUp":"Arrow")+current.skin));
        }
        if(contentChanged) {
            commands.set(HOST+"#StorageTooltipName.Text",current.name);commands.set(HOST+"#StorageTooltipId.Text",current.id);
            commands.set(HOST+"#StorageTooltipQuality.Text",current.quality);commands.set(HOST+"#StorageTooltipQuality.Visible",current.showQuality);
            commands.set(HOST+"#StorageTooltipDescription.Text",String.join("\n",descriptionLines));commands.set(HOST+"#StorageTooltipDescriptionGroup.Visible",!descriptionLines.isEmpty());
            var stats = Message.join(Message.raw(String.join("\n", emcLines)).color("#FFD700"));
            if (!statLines.isEmpty()) {
                stats.insert(Message.raw((emcLines.isEmpty() ? "" : "\n") + String.join("\n", statLines)).color("#bca57a"));
            }
            commands.set(HOST+"#StorageTooltipStats.TextSpans",stats);
            commands.set(HOST+"#StorageTooltipStatsGroup.Visible",statCount > 0);
            commands.set(HOST+"#StorageTooltip.Background",Value.ref(UI_DOCUMENT,"Body"+current.skin));
            commands.set(HOST+"#StorageTooltipName.Style",Value.ref(UI_DOCUMENT,"Name"+current.skin));
            mounted=current;
        }
        if(!visible) commands.set(HOST+"#StorageTooltip.Visible",true);
        visible=true;
    }
}
