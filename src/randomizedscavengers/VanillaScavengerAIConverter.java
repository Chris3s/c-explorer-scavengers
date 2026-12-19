package randomizedscavengers;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.procgen.themes.RuinsFleetRouteManager;
import org.apache.log4j.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * RuinsThemeGenerator.populateMain() creates vanilla RuinsFleetRouteManager
 * instances directly and registers them via system.addScript(...) during
 * sector generation - there's no plugin hook to intervene at that point.
 * Instead, this runs once at game load, scans every system's already-
 * registered scripts, and replaces any plain RuinsFleetRouteManager with
 * our RSRuinsFleetRouteManager subclass (same spawn logic, different AI).
 *
 * IMPORTANT - not verified against the real API: getScripts()/removeScript()
 * on StarSystemAPI are inferred method names based on common Starsector
 * modding patterns; I have not seen StarSystemAPI's actual source. If these
 * don't compile, check your IDE's autocomplete on a StarSystemAPI instance
 * for the correct method names (likely something equivalent to "get list of
 * EveryFrameScripts attached to this location" and "remove one of them").
 *
 * Note this only affects fleets spawned AFTER conversion - any scavenger
 * fleet already active in-system at the moment this runs keeps whatever AI
 * it was already given until it completes its route naturally.
 */
public class VanillaScavengerAIConverter {

	private static final Logger log = Global.getLogger(VanillaScavengerAIConverter.class);

	public static void run() {
		int converted = 0;

		for (StarSystemAPI system : Global.getSector().getStarSystems()) {
			List<EveryFrameScript> scripts = new ArrayList<EveryFrameScript>(system.getScripts());

			for (EveryFrameScript script : scripts) {
				if (script instanceof RSRuinsFleetRouteManager) continue; // already converted
				if (!(script instanceof RuinsFleetRouteManager)) continue;

				system.removeScript(script);
				system.addScript(new RSRuinsFleetRouteManager(system));
				converted++;
			}
		}

		log.info("RandomizedScavengers: converted " + converted + " vanilla RuinsFleetRouteManager instance(s).");
	}

	private VanillaScavengerAIConverter() {}
}
