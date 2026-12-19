package randomizedscavengers;

/**
 * All tunable thresholds in one place. Adjust freely without touching logic.
 */
public class RSConfig {

	// ===== Ship pool injection (faction knownShips) =====
	public static final float SHIP_MIN_RARITY = 0.01f;
	public static final float SHIP_MAX_RARITY = 0.6f;
	public static final String SHIP_TIER_TAG = "hist3t";
	public static final String SHIP_EXCLUDE_TAG = "remnant";
	public static final String[] SHIP_ID_DENYLIST = { "omega", "threat", "dweller" };
	public static final float INJECTED_HULL_WEIGHT = 0.15f;

	// ===== Weapon pool injection (faction knownWeapons) =====
	public static final int WEAPON_MIN_TIER = 3;
	public static final String WEAPON_EXCLUDE_TAG_RESTRICTED = "restricted";
	public static final String WEAPON_EXCLUDE_HINT_SYSTEM = "SYSTEM";

	// ===== Guaranteed post-spawn rare ship injection =====
	// Chance, per eligible scavenger fleet spawn, that a rare hull gets
	// force-added on top of the normal roll.
	public static final float RARE_SHIP_GUARANTEE_CHANCE = 1.0f;
	// Allowed hull sizes per fleet type are handled directly in
	// RareShipGuarantee (frigate for small, destroyer-cruiser for medium,
	// cruiser-capital for large). Guarantee is set to 100% because the
	// roaming fleet POPULATION is now the scarcity lever (see below) rather
	// than a per-fleet dice roll - every roaming fleet that exists should
	// feel like a genuine find.

	// ===== Roaming multi-system spawner =====
	// How many roaming fleets exist at new-game start, seeded immediately
	// rather than waiting on the normal interval/chance gate.
	public static final int ROAM_INITIAL_SEED_COUNT = 4;
	// Ongoing replenishment after the initial seed is deliberately rare -
	// these are meant to feel like a small, persistent population of
	// notable fleets, not a steady stream.
	public static final float ROAM_CHECK_MIN_DAYS = 20f;
	public static final float ROAM_CHECK_MAX_DAYS = 35f;
	// Chance per check that a new roaming route actually spawns.
	public static final float ROAM_SPAWN_CHANCE = 0.2f;
	// How many ruins/salvage systems a single roaming fleet visits before
	// heading home.
	public static final int ROAM_MIN_STOPS = 2;
	public static final int ROAM_MAX_STOPS = 4;
	// Cap on concurrent roaming routes sector-wide. Kept close to the
	// initial seed count so the population stays small - this is the
	// actual scarcity lever, not the per-fleet guarantee chance above.
	public static final int ROAM_MAX_CONCURRENT_ROUTES = 5;

	// Quality override applied to roaming fleets specifically (via
	// RouteManager.OptionalFleetData.quality) - raises weapon tier
	// probability and s-mod count for these fleets only. Vanilla's
	// per-system fleets are untouched, so this doesn't affect scavengers
	// broadly, just this small, deliberately rare population.
	// Scale is inferred from DefaultFleetInflater's tier-probability
	// formula (roughly 0-1, capped effect at 0.9); not independently
	// confirmed against Misc.getShipQuality's actual output range, so
	// worth sanity-checking in a test run rather than assuming this value
	// is exactly right.
	public static final float ROAM_QUALITY_OVERRIDE = 1.0f;

	private RSConfig() {}
}