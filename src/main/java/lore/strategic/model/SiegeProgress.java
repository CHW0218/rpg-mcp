package lore.strategic.model;

/** A province's siege: the besieging realm and months of progress (spec 2.2, 8.3). */
public final class SiegeProgress {
	public final int besieger;
	public int months;
	/**
	 * Half a month of progress: a winter month counts for half (code design stage 10, section 4).
	 */
	public boolean half;

	public SiegeProgress(int besieger) {
		this.besieger = besieger;
	}
}
