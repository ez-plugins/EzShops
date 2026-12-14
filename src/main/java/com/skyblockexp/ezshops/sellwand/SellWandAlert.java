package com.skyblockexp.ezshops.sellwand;

import java.util.UUID;

/**
 * A suspicious sell wand use that admins should know about.
 *
 * @param reason     why the use is suspicious
 * @param playerId   the player who used the wand
 * @param playerName the player's name
 * @param wandId     the wand id on the item, or null when the tag was malformed
 * @param typeId     the wand type id on the item, or null when the tag was malformed
 * @param location   human readable player location ({@code world x y z})
 */
public record SellWandAlert(Reason reason, UUID playerId, String playerName, UUID wandId, String typeId,
        String location) {

    /** Why a wand use is suspicious. */
    public enum Reason {
        /** The item is a stale copy: another copy of the same wand was used since this one was last synced. */
        DUPLICATE_COPY,
        /** The wand id is not registered: forged, edited, or already used up (possibly a duplicate of a spent wand). */
        UNREGISTERED_WAND,
        /** The item has a sell wand tag that cannot be parsed. */
        MALFORMED_TAG
    }
}
