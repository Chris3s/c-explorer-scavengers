package randomizedscavengers;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FleetAssignment;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.fleets.RouteManager.RouteData;
import com.fs.starfarer.api.impl.campaign.fleets.RouteManager.RouteSegment;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.procgen.themes.ScavengerFleetAssignmentAI;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import org.lwjgl.util.vector.Vector2f;

import java.util.HashSet;
import java.util.Set;

/**
 * Minimal, deliberately light-touch fix for vanilla's per-system stationary
 * scavenger fleets: keeps the original single-target-pick behavior and
 * flavor text entirely intact, and only addresses the actual bug - vanilla
 * gives a picked jump point the same 5-10 day dwell as a real salvage
 * target, since RemnantSeededFleetManager.pickEntityToGuard puts both in
 * one equally-weighted pool. Here, jump points stay a valid (low-weight)
 * pick for flavor, but get a much shorter dwell.
 *
 * This is intentionally NOT the full sequential multi-target visit chain
 * used by RSScavengerFleetAssignmentAI - that behavior is reserved for our
 * own roaming fleets. Vanilla's per-system fleets keep their original
 * "pick one thing, patrol it, done" shape.
 */
public class RSVanillaScavengerFleetAssignmentAI extends ScavengerFleetAssignmentAI {

	private static final float JUMP_POINT_DWELL_MIN_DAYS = 1f;
	private static final float JUMP_POINT_DWELL_RANDOM_DAYS = 1f; // 1-2 days, vs vanilla's 5-10

	public RSVanillaScavengerFleetAssignmentAI(CampaignFleetAPI fleet, RouteData route, boolean pirate) {
		super(fleet, route, pirate);
	}

	@Override
	protected void addLocalAssignment(RouteSegment segment, boolean justSpawned) {
		boolean pickSpecificEntity = (float) Math.random() > 0.2f
				&& segment.from != null
				&& segment.from.getContainingLocation() != null
				&& !segment.from.getContainingLocation().isHyperspace();

		if (!pickSpecificEntity) {
			super.addLocalAssignment(segment, justSpawned);
			return;
		}

		StarSystemAPI system = (StarSystemAPI) segment.from.getContainingLocation();
		Set<SectorEntityToken> jumpPoints = new HashSet<SectorEntityToken>(system.getJumpPoints());

		SectorEntityToken target = pickTarget(system);
		if (target == null) {
			super.addLocalAssignment(segment, justSpawned);
			return;
		}

		boolean isJumpPoint = jumpPoints.contains(target);

		if (justSpawned) {
			Vector2f loc = Misc.getPointAtRadius(new Vector2f(target.getLocation()), 500);
			fleet.setLocation(loc.x, loc.y);
		}

		float speed = Misc.getSpeedForBurnLevel(8);
		float dist = Misc.getDistance(fleet.getLocation(), target.getLocation());
		float seconds = dist / speed;
		float days = seconds / Global.getSector().getClock().getSecondsPerDay();

		if (isJumpPoint) {
			days += JUMP_POINT_DWELL_MIN_DAYS + JUMP_POINT_DWELL_RANDOM_DAYS * (float) Math.random();
		} else {
			days += 5f + 5f * (float) Math.random(); // unchanged from vanilla
		}

		fleet.addAssignment(FleetAssignment.PATROL_SYSTEM, target, days, "investigating");
	}

	/** Same pool/weighting as RemnantSeededFleetManager.pickEntityToGuard - unchanged from vanilla. */
	private SectorEntityToken pickTarget(StarSystemAPI system) {
		WeightedRandomPicker<SectorEntityToken> picker = new WeightedRandomPicker<SectorEntityToken>();

		for (SectorEntityToken entity : system.getEntitiesWithTag(Tags.SALVAGEABLE)) {
			float w = 1f;
			if (entity.hasTag(Tags.NEUTRINO_HIGH)) w = 3f;
			if (entity.hasTag(Tags.NEUTRINO_LOW)) w = 0.33f;
			picker.add(entity, w);
		}

		for (SectorEntityToken entity : system.getJumpPoints()) {
			picker.add(entity, 1f);
		}

		return picker.pick();
	}
}
