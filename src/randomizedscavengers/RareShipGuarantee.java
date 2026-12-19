package randomizedscavengers;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.impl.campaign.ids.FleetTypes;
import org.apache.log4j.Logger;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Rolls a chance, per eligible scavenger fleet, to force-add one rare hull
 * directly onto the fleet's member list - independent of the faction
 * quality/doctrine roll entirely. This is a true guarantee, not a biased
 * probability.
 *
 * Candidate hull size is scaled to fleet size:
 *   small  fleets -> frigates only
 *   medium fleets -> destroyers to cruisers
 *   large  fleets -> cruisers to capitals
 *
 * Call right after a scavenger fleet is created (post FleetFactoryV3).
 */
public class RareShipGuarantee {

	private static final Logger log = Global.getLogger(RareShipGuarantee.class);

	private static final Map<String, EnumSet<HullSize>> ALLOWED_SIZES_BY_FLEET_TYPE =
			new java.util.HashMap<String, EnumSet<HullSize>>();
	static {
		ALLOWED_SIZES_BY_FLEET_TYPE.put(FleetTypes.SCAVENGER_SMALL,
				EnumSet.of(HullSize.FRIGATE));
		ALLOWED_SIZES_BY_FLEET_TYPE.put(FleetTypes.SCAVENGER_MEDIUM,
				EnumSet.of(HullSize.DESTROYER, HullSize.CRUISER));
		ALLOWED_SIZES_BY_FLEET_TYPE.put(FleetTypes.SCAVENGER_LARGE,
				EnumSet.of(HullSize.CRUISER, HullSize.CAPITAL_SHIP));
	}

	// Cached per hull-size bucket, built lazily on first use since hull specs
	// aren't guaranteed fully loaded before game session start.
	private static Map<HullSize, List<String>> candidatesBySize = null;

	public static void maybeInject(CampaignFleetAPI fleet, String fleetType, Random random) {
		if (fleet == null) return;

		EnumSet<HullSize> allowedSizes = ALLOWED_SIZES_BY_FLEET_TYPE.get(fleetType);
		if (allowedSizes == null) return; // unknown fleet type, skip

		if (random.nextFloat() >= RSConfig.RARE_SHIP_GUARANTEE_CHANCE) return;

		String hullId = pickRandomHullFromSizes(allowedSizes, random);
		if (hullId == null) return; // no qualifying hull at this size, nothing to inject

		try {
			FleetMemberAPI member = Global.getFactory().createFleetMember(FleetMemberType.SHIP, hullId);
			if (member == null) return;
			fleet.getFleetData().addFleetMember(member);
			log.info("RandomizedScavengers: injected guaranteed rare hull '" + hullId
					+ "' into " + fleetType + " fleet '" + fleet.getName() + "'.");
		} catch (Exception e) {
			// Guard against any hull that turns out to be non-spawnable for
			// reasons the spec filter didn't catch - never let this take
			// down fleet spawning.
			log.warn("RandomizedScavengers: failed to inject hull '" + hullId + "'", e);
		}
	}

	private static String pickRandomHullFromSizes(EnumSet<HullSize> sizes, Random random) {
		Map<HullSize, List<String>> bySize = getCandidatesBySize();

		List<String> pool = new ArrayList<String>();
		for (HullSize size : sizes) {
			List<String> forSize = bySize.get(size);
			if (forSize != null) pool.addAll(forSize);
		}
		if (pool.isEmpty()) return null;

		return pool.get(random.nextInt(pool.size()));
	}

	private static Map<HullSize, List<String>> getCandidatesBySize() {
		if (candidatesBySize != null) return candidatesBySize;

		Map<HullSize, List<String>> result = new EnumMap<HullSize, List<String>>(HullSize.class);
		for (HullSize size : HullSize.values()) {
			result.put(size, new ArrayList<String>());
		}

		for (ShipHullSpecAPI spec : Global.getSettings().getAllShipHullSpecs()) {
			if (spec == null) continue;
			if (spec.hasTag("module_hull_bar_only")) continue;
			if (!RarePoolInjector.qualifiesAsRareShip(spec)) continue;
			if (RarePoolInjector.isDeniedShip(spec)) continue;

			HullSize size = spec.getHullSize();
			if (size == null) continue;

			List<String> bucket = result.get(size);
			if (bucket != null) bucket.add(spec.getHullId());
		}

		candidatesBySize = result;

		StringBuilder summary = new StringBuilder();
		for (HullSize size : HullSize.values()) {
			summary.append(size).append("=").append(result.get(size).size()).append(" ");
		}
		log.info("RandomizedScavengers: RareShipGuarantee candidate pool built - " + summary.toString().trim());

		return candidatesBySize;
	}

	private RareShipGuarantee() {}
}