package randomizedscavengers;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.Script;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FleetAssignment;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.fleets.RouteManager.RouteData;
import com.fs.starfarer.api.impl.campaign.fleets.RouteManager.RouteSegment;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.procgen.themes.ScavengerFleetAssignmentAI;
import com.fs.starfarer.api.util.Misc;
import org.lwjgl.util.vector.Vector2f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Replaces vanilla's single-target-pick-and-linger behavior with a proper
 * sequential visit chain for a system-stay segment:
 *
 *   arrive -> short pause (deciding) -> visit target 1 -> visit target 2
 *   -> ... -> visit last target -> pause at a jump point (preparing to
 *   leave) -> route advances to the next segment (leave system)
 *
 * Targets are every Tags.SALVAGEABLE entity in the system - this already
 * covers debris fields, derelict ships, derelict stations, and ruins-
 * bearing planets uniformly, since that's the same tag both
 * RuinsFleetRouteManager (system salvage-value scoring) and
 * RemnantSeededFleetManager (guard-target picking) use for the same
 * purpose. No separate type-specific handling needed.
 *
 * Chaining is done via the Script-callback overload of
 * fleet.addAssignment(...), the same pattern RouteFleetAssignmentAI itself
 * uses for addStartingAssignment/addEndingAssignment - each assignment's
 * callback triggers the next step once that assignment completes, rather
 * than everything being decided up front.
 */
public class RSScavengerFleetAssignmentAI extends ScavengerFleetAssignmentAI {

	private static final float SALVAGE_DWELL_MIN_DAYS = 5f;
	private static final float SALVAGE_DWELL_RANDOM_DAYS = 5f; // 5-10 days, matches vanilla's per-target duration

	private static final float JUMP_POINT_DWELL_MIN_DAYS = 1f;
	private static final float JUMP_POINT_DWELL_RANDOM_DAYS = 1f; // 1-2 days, brief "preparing to jump" pause

	// Tracks which system-stay segment we're currently working through, so
	// a fresh target queue only gets built once per system visit rather
	// than every time addLocalAssignment happens to get called again.
	private RouteSegment activeSystemSegment = null;
	private List<SectorEntityToken> remainingTargets = null;

	public RSScavengerFleetAssignmentAI(CampaignFleetAPI fleet, RouteData route, boolean pirate) {
		super(fleet, route, pirate);
	}

	@Override
	protected void addLocalAssignment(final RouteSegment segment, boolean justSpawned) {
		if (segment.from == null || segment.from.getContainingLocation() == null
				|| !(segment.from.getContainingLocation() instanceof StarSystemAPI)) {
			super.addLocalAssignment(segment, justSpawned);
			return;
		}

		if (activeSystemSegment != segment) {
			// Freshly entering this system-stay segment: build the visit
			// queue and go straight to the first target. (Previously did
			// an explicit arrival pause at segment.from - which for our
			// routes is sys.getCenter(), typically at/near the system's
			// star - causing fleets to visibly loiter right next to the
			// sun for a day or two. Travel time to the first real target,
			// calculated below from actual distance/speed, already
			// provides a natural "just arrived" delay without needing a
			// separate stop at the star.)
			activeSystemSegment = segment;
			StarSystemAPI system = (StarSystemAPI) segment.from.getContainingLocation();
			remainingTargets = buildShuffledTargetList(system);

			if (justSpawned) {
				Vector2f loc = Misc.getPointAtRadius(new Vector2f(segment.from.getLocation()), 500);
				fleet.setLocation(loc.x, loc.y);
			}

			visitNextTarget(segment);
			return;
		}

		visitNextTarget(segment);
	}

	private void visitNextTarget(final RouteSegment segment) {
		if (remainingTargets != null && !remainingTargets.isEmpty()) {
			SectorEntityToken target = remainingTargets.remove(0);

			float speed = Misc.getSpeedForBurnLevel(8);
			float dist = Misc.getDistance(fleet.getLocation(), target.getLocation());
			float seconds = dist / speed;
			float days = seconds / Global.getSector().getClock().getSecondsPerDay();
			days += SALVAGE_DWELL_MIN_DAYS + SALVAGE_DWELL_RANDOM_DAYS * (float) Math.random();

			fleet.addAssignment(FleetAssignment.PATROL_SYSTEM, target, days, "salvaging",
					visitNextScript(segment));
			return;
		}

		// All targets in this system visited - pause briefly at a jump
		// point, then actually advance the route (leave the system).
		StarSystemAPI system = (StarSystemAPI) segment.from.getContainingLocation();
		SectorEntityToken jp = pickJumpPoint(system);
		SectorEntityToken target = jp != null ? jp : segment.from;

		float days = JUMP_POINT_DWELL_MIN_DAYS + JUMP_POINT_DWELL_RANDOM_DAYS * (float) Math.random();
		fleet.addAssignment(FleetAssignment.PATROL_SYSTEM, target, days, "preparing to jump",
				goNextScript(segment)); // inherited - advances the overall route to the next segment
	}

	private Script visitNextScript(final RouteSegment segment) {
		return new Script() {
			public void run() {
				visitNextTarget(segment);
			}
		};
	}

	private List<SectorEntityToken> buildShuffledTargetList(StarSystemAPI system) {
		List<SectorEntityToken> list = new ArrayList<SectorEntityToken>(system.getEntitiesWithTag(Tags.SALVAGEABLE));
		Collections.shuffle(list);
		return list;
	}

	private SectorEntityToken pickJumpPoint(StarSystemAPI system) {
		List<SectorEntityToken> jps = new ArrayList<SectorEntityToken>(system.getJumpPoints());
		if (jps.isEmpty()) return null;
		return jps.get(new Random().nextInt(jps.size()));
	}
}