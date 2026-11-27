package dev.aponder.schemfoundry.item;

import dev.aponder.schemfoundry.config.BlueprintDefinition;
import dev.aponder.schemfoundry.config.Messages;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Creates and authenticates blueprint items. Identity lives in the PersistentDataContainer and is
 * signed with a server-secret HMAC, so edited or forged items are rejected. Usage state is NOT trusted
 * from the item: the {@link IssuanceLedger} is authoritative.
 */
public final class BlueprintItems {
    public record ItemData(String blueprintId, UUID token, UUID owner, long issuedAt) {
    }

    private final NamespacedKey keyBlueprint;
    private final NamespacedKey keyToken;
    private final NamespacedKey keyOwner;
    private final NamespacedKey keyIssued;
    private final NamespacedKey keySig;
    private final SecretKeySpec secret;
    private final ThreadLocal<Mac> mac;

    public BlueprintItems(String namespace, byte[] secretKey) {
        this.keyBlueprint = new NamespacedKey(namespace, "blueprint");
        this.keyToken = new NamespacedKey(namespace, "token");
        this.keyOwner = new NamespacedKey(namespace, "owner");
        this.keyIssued = new NamespacedKey(namespace, "issued");
        this.keySig = new NamespacedKey(namespace, "signature");
        this.secret = new SecretKeySpec(secretKey.clone(), "HmacSHA256");
        this.mac = ThreadLocal.withInitial(() -> {
            try {
                Mac m = Mac.getInstance("HmacSHA256");
                m.init(secret);
                return m;
            } catch (NoSuchAlgorithmException | InvalidKeyException e) {
                throw new IllegalStateException("HMAC unavailable", e);
            }
        });
    }

    public ItemStack create(BlueprintDefinition def, UUID token, UUID owner, long issuedAt, String usesLine) {
        ItemStack item = new ItemStack(def.itemMaterial, 1);
        ItemMeta meta = item.getItemMeta();
        setName(meta, Messages.itemText(def.itemName));
        List<String> lore = new ArrayList<>(Messages.itemLines(def.itemLore));
        if (usesLine != null) {
            lore.add(Messages.itemText(usesLine));
        }
        lore.add(Messages.itemText("<dark_gray>#" + token.toString().substring(0, 8)));
        setLore(meta, lore);
        if (def.customModelData != null) {
            applyModelData(meta, def.customModelData);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(keyBlueprint, PersistentDataType.STRING, def.id);
        pdc.set(keyToken, PersistentDataType.STRING, token.toString());
        if (owner != null) {
            pdc.set(keyOwner, PersistentDataType.STRING, owner.toString());
        }
        pdc.set(keyIssued, PersistentDataType.LONG, issuedAt);
        pdc.set(keySig, PersistentDataType.STRING, sign(def.id, token, owner, issuedAt));
        item.setItemMeta(meta);
        return item;
    }

    /** Legacy-string item text works on Spigot and Paper (deprecated on Paper in favour of Adventure). */
    @SuppressWarnings("deprecation")
    public static void setName(ItemMeta meta, String legacy) {
        meta.setDisplayName(legacy);
    }

    @SuppressWarnings("deprecation")
    public static void setLore(ItemMeta meta, List<String> legacy) {
        meta.setLore(legacy);
    }

    @SuppressWarnings("deprecation")
    private static void applyModelData(ItemMeta meta, int value) {
        // Deprecated on 1.21.4+ in favour of item model components, but still honoured by clients.
        meta.setCustomModelData(value);
    }

    /** Cheap check: does the item carry SchemFoundry data at all (signed or not)? */
    public boolean isBlueprint(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(keyBlueprint, PersistentDataType.STRING);
    }

    /** @return the authenticated data, or empty if the item is not a blueprint or its signature is invalid */
    public Optional<ItemData> read(ItemStack item) {
        if (!isBlueprint(item)) {
            return Optional.empty();
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        try {
            String id = pdc.get(keyBlueprint, PersistentDataType.STRING);
            String tokenText = pdc.get(keyToken, PersistentDataType.STRING);
            String ownerText = pdc.get(keyOwner, PersistentDataType.STRING);
            Long issued = pdc.get(keyIssued, PersistentDataType.LONG);
            String sig = pdc.get(keySig, PersistentDataType.STRING);
            if (id == null || tokenText == null || issued == null || sig == null) {
                return Optional.empty();
            }
            UUID token = UUID.fromString(tokenText);
            UUID owner = ownerText == null ? null : UUID.fromString(ownerText);
            String expected = sign(id, token, owner, issued);
            if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                    sig.getBytes(StandardCharsets.US_ASCII))) {
                return Optional.empty();
            }
            return Optional.of(new ItemData(id, token, owner, issued));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    String sign(String blueprintId, UUID token, UUID owner, long issuedAt) {
        String payload = "v1|" + blueprintId + "|" + token + "|" + (owner == null ? "-" : owner) + "|" + issuedAt;
        return HexFormat.of().formatHex(mac.get().doFinal(payload.getBytes(StandardCharsets.UTF_8)));
    }
}
