package randomizedscavengers;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.loading.WeaponSpecAPI;
import org.apache.log4j.Logger;

import java.util.List;

/**
 * Scans every loaded ship hull and weapon spec (base game + all active mods)
 * and injects qualifying "rare" entries into the scavengers faction's known
 * pools. Entirely rarity/tier/tag driven - no hardcoded IDs, so it adapts
 * automatically to whatever mods are installed.
 *
 * Call once from the mod plugin's onGameLoad.
 */
public class RarePoolInjector {

	private static final Logger log = Global.getLogger(RarePoolInjector.class);
	private static final String FACTION_ID = "scavengers";

	public static void run() {
		FactionAPI scavengers = Global.getSector().getFaction(FACTION_ID);
		if (scavengers == null) {
			log.warn("RandomizedScavengers: faction '" + FACTION_ID + "' not found, skipping pool injection.");
			return;
		}

		int ships = injectRareShips(scavengers);
		int weapons = injectRareWeapons(scavengers);

		log.info("RandomizedScavengers: injected " + ships + " ship hulls and "
				+ weapons + " weapons into '" + FACTION_ID + "' pools.");
	}

	// ---------------------------------------------------------------
	// Ships
	// ---------------------------------------------------------------

	private static int injectRareShips(FactionAPI scavengers) {
		int count = 0;

		List<ShipHullSpecAPI> allHulls = Global.getSettings().getAllShipHullSpecs();
		for (ShipHullSpecAPI spec : allHulls) {
			if (spec == null) continue;
			if (spec.hasTag("module_hull_bar_only")) continue;

			if (!qualifiesAsRareShip(spec)) continue;
			if (isDeniedShip(spec)) continue;

			String hullId = spec.getHullId();
			scavengers.addKnownShip(hullId, false);
			scavengers.getHullFrequency().put(hullId, RSConfig.INJECTED_HULL_WEIGHT);
			count++;
		}

		return count;
	}

	/** Exposed so the guaranteed-injection spawner logic can reuse the same rule. */
	public static boolean qualifiesAsRareShip(ShipHullSpecAPI spec) {
		float rarity = spec.getRarity();
		boolean rareEnough = rarity >= RSConfig.SHIP_MIN_RARITY && rarity <= RSConfig.SHIP_MAX_RARITY;
		boolean isTier3 = spec.hasTag(RSConfig.SHIP_TIER_TAG);
		return rareEnough || isTier3;
	}

	public static boolean isDeniedShip(ShipHullSpecAPI spec) {
		if (spec.hasTag(RSConfig.SHIP_EXCLUDE_TAG)) return true;

		String hullId = spec.getHullId();
		if (hullId == null) return true; // paranoia, shouldn't happen
		String lower = hullId.toLowerCase();
		for (String denied : RSConfig.SHIP_ID_DENYLIST) {
			if (lower.contains(denied)) return true;
		}
		return false;
	}

	// ---------------------------------------------------------------
	// Weapons
	// ---------------------------------------------------------------

	private static int injectRareWeapons(FactionAPI scavengers) {
		int count = 0;

		List<WeaponSpecAPI> allWeapons = Global.getSettings().getAllWeaponSpecs();
		for (WeaponSpecAPI spec : allWeapons) {
			if (spec == null) continue;

			if (!qualifiesAsRareWeapon(spec)) continue;
			if (isDeniedWeapon(spec)) continue;

			scavengers.addKnownWeapon(spec.getWeaponId(), false);
			count++;
		}

		return count;
	}

	public static boolean qualifiesAsRareWeapon(WeaponSpecAPI spec) {
		boolean isTier3Plus = spec.getTier() >= RSConfig.WEAPON_MIN_TIER;

		// "Populated rarity" - vanilla leaves this at 0/unset for ordinary
		// weapons; anything with a real value set is deliberately flagged.
		// getRarity() on WeaponSpecAPI returns a float; treat > 0 as "set".
		boolean hasRarityFlag = spec.getRarity() > 0f;

		return isTier3Plus || hasRarityFlag;
	}

	public static boolean isDeniedWeapon(WeaponSpecAPI spec) {
		if (spec.hasTag(RSConfig.WEAPON_EXCLUDE_TAG_RESTRICTED)) return true;

		String hints = spec.getAIHints() == null ? "" : spec.getAIHints().toString();
		if (hints.contains(RSConfig.WEAPON_EXCLUDE_HINT_SYSTEM)) return true;

		return false;
	}

	private RarePoolInjector() {}
}
