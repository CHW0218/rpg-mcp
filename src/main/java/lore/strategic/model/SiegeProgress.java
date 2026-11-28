package lore.strategic.model;

/** A province's siege: the besieging realm and months of progress (spec 2.2, 8.3). */
public final class SiegeProgress {
	public final int besieger;
	public int months;

	public SiegeProgress(int besieger) {
		this.besieger = besieger;
	}
}
