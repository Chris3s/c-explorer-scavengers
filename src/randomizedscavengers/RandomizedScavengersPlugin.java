package randomizedscavengers;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;
import org.apache.log4j.Logger;

public class RandomizedScavengersPlugin extends BaseModPlugin {

	private static final Logger log = Global.getLogger(RandomizedScavengersPlugin.class);

	@Override
	public void onGameLoad(boolean newGame) {
		RarePoolInjector.run();

		// VanillaScavengerAIConverter and seedInitialFleets are deliberately
		// NOT called here - see RoamingScavengerManager's deferred-init
		// comment for why (sector generation may not be finished yet at
		// this point on a new game).
		Global.getSector().addTransientScript(new RoamingScavengerManager(newGame));
		log.info("RandomizedScavengers: roaming scavenger manager registered.");
	}
}