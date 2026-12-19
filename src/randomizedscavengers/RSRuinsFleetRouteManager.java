package randomizedscavengers;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.fleets.RouteManager.RouteData;
import com.fs.starfarer.api.impl.campaign.ids.FleetTypes;
import com.fs.starfarer.api.impl.campaign.procgen.themes.RuinsFleetRouteManager;
import com.fs.starfarer.api.util.WeightedRandomPicker;

import java.util.Random;

/**
 * Identical to vanilla's RuinsFleetRouteManager in every respect (fleet
 * count cap, spawn interval, ship composition via the inherited
 * createScavenger(...)) except the AI attached to each spawned fleet:
 * RSScavengerFleetAssignmentAI (sequential ruins/debris/derelict visit
 * chain) instead of vanilla's ScavengerFleetAssignmentAI (single-target,
 * jump-point-prone pick).
 *
 * Not constructed directly - vanilla's own RuinsThemeGenerator creates the
 * original RuinsFleetRouteManager instances during sector generation.
 * VanillaScavengerAIConverter finds those already-registered instances
 * post-generation and swaps them for this subclass instead.
 */
public class RSRuinsFleetRouteManager extends RuinsFleetRouteManager {

	public RSRuinsFleetRouteManager(StarSystemAPI system) {
		super(system);
	}

	@Override
	public CampaignFleetAPI spawnFleet(RouteData route) {
		Random random = route.getRandom();

		WeightedRandomPicker<String> picker = new WeightedRandomPicker<String>(random);
		picker.add(FleetTypes.SCAVENGER_SMALL, 10f);
		picker.add(FleetTypes.SCAVENGER_MEDIUM, 15f);
		picker.add(FleetTypes.SCAVENGER_LARGE, 5f);

		String type = picker.pick();
		boolean pirate = random.nextBoolean();

		CampaignFleetAPI fleet = createScavenger(type, system.getLocation(), route, route.getMarket(), pirate, random);
		if (fleet == null) return null;

		fleet.addScript(new RSVanillaScavengerFleetAssignmentAI(fleet, route, pirate));

		// Deliberately NOT calling RareShipGuarantee here - vanilla's
		// per-system fleets are meant to stay light-touch (AI behavior
		// fixed only), with guaranteed-rare-ship treatment reserved for
		// the small, deliberately special Explorer population. This call
		// was left over from an earlier version and, now that
		// RARE_SHIP_GUARANTEE_CHANCE is 100%, was silently giving every
		// converted vanilla fleet a guaranteed rare hull too.

		return fleet;
	}
}