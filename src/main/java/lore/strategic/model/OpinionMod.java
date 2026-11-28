package lore.strategic.model;

/** A decaying opinion modifier held by one realm toward another (spec 2.3, 7.1). */
public final class OpinionMod {
	public final int other;
	public final ModKind kind;
	public double value;

	public OpinionMod(int other, ModKind kind) {
		this.other = other;
		this.kind = kind;
		this.value = kind.startValue();
	}
}
