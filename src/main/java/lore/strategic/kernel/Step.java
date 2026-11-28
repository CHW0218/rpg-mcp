package lore.strategic.kernel;

import lore.strategic.model.World;

/** A step a module runs in a monthly or yearly phase. */
public interface Step {
	void run(World w);
}
