package randomizedscavengers;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.fleets.BaseRouteFleetManager;
import com.fs.starfarer.api.impl.campaign.fleets.RouteManager;
import com.fs.starfarer.api.impl.campaign.fleets.RouteManager.OptionalFleetData;
import com.fs.starfarer.api.impl.campaign.fleets.RouteManager.RouteData;
import com.fs.starfarer.api.impl.campaign.fleets.RouteManager.RouteSegment;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.FleetTypes;
import com.fs.starfarer.api.impl.campaign.procgen.themes.RuinsFleetRouteManager;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import org.apache.log4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Additive spawner, separate from vanilla's per-system RuinsFleetRouteManager.
 * Instead of one fleet staying at one ruins system, this builds a route that
 * chains several qualifying systems together, so a single fleet visibly
 * roams between debris zones before heading home. Reuses vanilla's own
 * RuinsFleetRouteManager.createScavenger(...) for the actual ship roll, so
 * it stays consistent with normal scavenger fleet composition and correctly
 * picks up the rare-pool injection from RarePoolInjector.
 *
 * Scheduling and concurrency capping is handled entirely by
 * BaseRouteFleetManager.advance() - it calls getRouteSourceId()/getMaxFleets()
 * to gate via RouteManager.getNumRoutesFor(id) before ever calling
 * addRouteFleetIfPossible(), so this class only needs to implement the
 * actual route-building logic, not its own interval/cap bookkeeping.
 *
 * Registered once as a persistent EveryFrameScript from the mod plugin.
 */
public class RoamingScavengerManager extends BaseRouteFleetManager {

	private static final Logger log = Global.getLogger(RoamingScavengerManager.class);

	// Stable across the whole manager - this is what RouteManager uses to
	// count existing routes against getMaxFleets(). Must NOT be unique per
	// call, or the cap never actually gates anything.
	private static final String ROUTE_SOURCE_ID = "randomizedscavengers_roam";

	private final boolean newGame;
	private boolean deferredInitDone = false;

	public RoamingScavengerManager(boolean newGame) {
		super(RSConfig.ROAM_CHECK_MIN_DAYS, RSConfig.ROAM_CHECK_MAX_DAYS);
		this.newGame = newGame;
	}

	@Override
	public void advance(float amount) {
		if (!deferredInitDone) {
			// Deliberately NOT done in onGameLoad: on a new game,
			// RuinsThemeGenerator (which populates Tags.SALVAGEABLE
			// entities and creates vanilla's own RuinsFleetRouteManager
			// scripts) may not have finished running yet at that point -
			// confirmed by a test run where VanillaScavengerAIConverter
			// found 0 vanilla instances to convert and seedInitialFleets
			// silently found 0 qualifying systems, versus 17 conversions
			// in an otherwise-identical earlier test. By the time advance()
			// is actually ticking, sector generation is guaranteed
			// complete, since the player couldn't be in control otherwise.
			deferredInitDone = true;
			VanillaScavengerAIConverter.run();
			if (newGame) {
				seedInitialFleets();
			}
		}

		super.advance(amount);
	}

	@Override
	protected String getRouteSourceId() {
		return ROUTE_SOURCE_ID;
	}

	@Override
	protected int getMaxFleets() {
		return RSConfig.ROAM_MAX_CONCURRENT_ROUTES;
	}

	@Override
	protected void addRouteFleetIfPossible() {
		// Extra randomness on top of the interval itself, so routes don't
		// spawn on every single elapsed interval.
		if ((float) Math.random() >= RSConfig.ROAM_SPAWN_CHANCE) return;

		buildAndSpawnRoute();
	}

	/**
	 * Seeds the initial roaming fleet population directly at new-game
	 * start, bypassing the normal interval/chance gate - these fleets
	 * should exist immediately rather than the player waiting weeks for
	 * the first one to randomly roll.
	 */
	public void seedInitialFleets() {
		int count = Math.min(RSConfig.ROAM_INITIAL_SEED_COUNT, RSConfig.ROAM_MAX_CONCURRENT_ROUTES);
		int succeeded = 0;
		for (int i = 0; i < count; i++) {
			if (buildAndSpawnRoute()) succeeded++;
		}
		log.info("RandomizedScavengers: seeded " + succeeded + "/" + count + " initial roaming fleet route(s).");
	}

	private boolean buildAndSpawnRoute() {
		List<StarSystemAPI> qualifying = getQualifyingSystems();
		if (qualifying.size() < RSConfig.ROAM_MIN_STOPS) {
			log.info("RandomizedScavengers: roaming route build failed - only " + qualifying.size()
					+ " qualifying system(s) found (need at least " + RSConfig.ROAM_MIN_STOPS + ").");
			return false;
		}

		int numStops = RSConfig.ROAM_MIN_STOPS
				+ (int) (Math.random() * (RSConfig.ROAM_MAX_STOPS - RSConfig.ROAM_MIN_STOPS + 1));
		numStops = Math.min(numStops, qualifying.size());

		List<StarSystemAPI> stops = pickRandomStops(qualifying, numStops);
		if (stops.isEmpty()) {
			log.info("RandomizedScavengers: roaming route build failed - pickRandomStops returned empty.");
			return false;
		}

		MarketAPI market = pickSourceMarket(stops.get(0));
		if (market == null) {
			log.info("RandomizedScavengers: roaming route build failed - no eligible source market found.");
			return false;
		}

		String id = getRouteSourceId();
		Long seed = new Random().nextLong();

		OptionalFleetData extra = new OptionalFleetData(market);
		// Bumps weapon tier probability (and likely s-mod count) for these
		// specific roaming fleets - see RSConfig.ROAM_QUALITY_OVERRIDE for
		// the caveat on exact scale confidence.
		extra.quality = RSConfig.ROAM_QUALITY_OVERRIDE;

		RouteData route = RouteManager.getInstance().addRoute(id, market, seed, extra, this);

		buildMultiStopSegments(route, market, stops);

		log.info("RandomizedScavengers: roaming route built - source " + market.getName()
				+ ", " + stops.size() + " stop(s): " + stopNames(stops));
		return true;
	}

	private String stopNames(List<StarSystemAPI> stops) {
		StringBuilder sb = new StringBuilder();
		for (StarSystemAPI sys : stops) {
			if (sb.length() > 0) sb.append(", ");
			sb.append(sys.getName());
		}
		return sb.toString();
	}

	private void buildMultiStopSegments(RouteData route, MarketAPI market, List<StarSystemAPI> stops) {
		float prepDays = 2f + (float) Math.random() * 3f;
		route.addSegment(new RouteSegment(prepDays, market.getPrimaryEntity()));

		SectorEntityToken from = market.getPrimaryEntity();
		for (StarSystemAPI sys : stops) {
			float distLY = Misc.getDistanceLY(from.getLocationInHyperspace(), sys.getLocation());
			float travelDays = distLY * 1.5f;
			float stayDays = 6f + (float) Math.random() * 6f; // shorter per-stop stay than vanilla's single long stay

			route.addSegment(new RouteSegment(travelDays, from, sys.getCenter()));
			route.addSegment(new RouteSegment(stayDays, sys.getCenter()));

			from = sys.getCenter();
		}

		float distBackLY = Misc.getDistanceLY(from.getLocationInHyperspace(), market.getLocationInHyperspace());
		float travelBackDays = distBackLY * 1.5f;
		float endDays = 8f + (float) Math.random() * 3f;

		route.addSegment(new RouteSegment(travelBackDays, from, market.getPrimaryEntity()));
		route.addSegment(new RouteSegment(endDays, market.getPrimaryEntity()));
	}

	public CampaignFleetAPI spawnFleet(RouteData route) {
		Random random = route.getRandom();

		WeightedRandomPicker<String> picker = new WeightedRandomPicker<String>(random);
		// Skew toward medium/large since these are the "worth intercepting"
		// roaming fleets - small ones stay on vanilla's normal spawner.
		picker.add(FleetTypes.SCAVENGER_MEDIUM, 15f);
		picker.add(FleetTypes.SCAVENGER_LARGE, 10f);

		String type = picker.pick();
		boolean pirate = random.nextBoolean();

		CampaignFleetAPI fleet = RuinsFleetRouteManager.createScavenger(
				type, route.getMarket().getLocationInHyperspace(), route, route.getMarket(), pirate, random);
		if (fleet == null) return null;

		// Distinguish roaming fleets from vanilla's stationary scavengers
		// by name, since they're a deliberately small, notable population.
		fleet.setName("Explorer");

		fleet.addScript(new RSScavengerFleetAssignmentAI(fleet, route, pirate));

		RareShipGuarantee.maybeInject(fleet, type, random);

		return fleet;
	}

	public boolean shouldCancelRouteAfterDelayCheck(RouteData data) {
		return false;
	}

	public boolean shouldRepeat(RouteData route) {
		return false;
	}

	public void reportAboutToBeDespawnedByRouteManager(RouteData route) {
		// No manual bookkeeping needed - RouteManager itself tracks active
		// routes per source id for the getMaxFleets() cap.
	}

	// ---------------------------------------------------------------

	private List<StarSystemAPI> getQualifyingSystems() {
		List<StarSystemAPI> result = new ArrayList<StarSystemAPI>();
		for (StarSystemAPI sys : Global.getSector().getStarSystems()) {
			float salvage = RuinsFleetRouteManager.getVeryApproximateSalvageValue(sys);
			if (salvage > 0) result.add(sys);
		}
		return result;
	}

	private List<StarSystemAPI> pickRandomStops(List<StarSystemAPI> from, int count) {
		List<StarSystemAPI> pool = new ArrayList<StarSystemAPI>(from);
		List<StarSystemAPI> result = new ArrayList<StarSystemAPI>();
		Random random = new Random();
		while (result.size() < count && !pool.isEmpty()) {
			int idx = random.nextInt(pool.size());
			result.add(pool.remove(idx));
		}
		return result;
	}

	private MarketAPI pickSourceMarket(StarSystemAPI nearSystem) {
		WeightedRandomPicker<MarketAPI> markets = new WeightedRandomPicker<MarketAPI>();

		for (MarketAPI market : Global.getSector().getEconomy().getMarketsCopy()) {
			if (market.getFaction().isHostileTo(Factions.INDEPENDENT)) continue;
			if (market.getContainingLocation() == null) continue;
			if (market.getContainingLocation().isHyperspace()) continue;
			if (market.isHidden()) continue;

			float distLY = Misc.getDistanceLY(nearSystem.getLocation(), market.getLocationInHyperspace());
			float weight = market.getSize();

			float f = Math.max(0.1f, 1f - Math.min(1f, distLY / 20f));
			f *= f;
			weight *= f;

			markets.add(market, weight);
		}

		return markets.pick();
	}
}