package lore.strategic.kernel;

/** A part of the simulation that declares its steps, listeners and acts once per world. */
public interface Module {
	String name();

	void install(Registry r);
}
