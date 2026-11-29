package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Names;

/**
 * The mood of a place, from its state and the last sixty years (code design nature, sections 1 and
 * 2), and what a hand for hire of such a place was before.
 */
enum Mood {
	FRONTIER("on the edge of the deep wild", past("a hunter who knew the wild's edge better than the town",
			"the hunter"), past("a warden's rider who kept the bounds against what comes out of the wild",
					"the warden's rider"), past("a trapper who lost a partner beyond the last farms",
							"the trapper"), past(
									"a guide who took travellers through the wild and brought most of them back",
									"the guide"), past("a shepherd who kept flocks where the wolves come down",
											"the shepherd")),
	WAR_SCARRED("scarred by war in living memory", past("a levy spearman turned out when the war ended",
			"the spearman"), past("a deserter who walked home from a lost siege",
					"the deserter"), past("a bowman of the levy who still counts the dead", "the bowman"), past(
							"a farmer's child whose fields were burned in the fighting", "of the burned farm"), past(
									"a sapper who dug under walls and came out alive", "the sapper")),
	PLAGUED("struck by plague in living memory", past("a gravedigger in the plague years", "the gravedigger"), past(
			"a watch hand who kept the sick behind the barrier",
			"of the barrier"), past("a carter who drove the dead out of town",
					"the carter"), past("a plague orphan raised by the town watch", "the orphan")),
	RESTLESS("its people restless", past("a rioter who ran before the watch could catch up", "the runaway"), past(
			"a strike-breaker the guilds paid and then forgot",
			"the strike-breaker"), past("a tax-gatherer's guard who was stoned in the market",
					"the tax guard"), past("a poacher tired of running", "the poacher")),
	RICH("flourishing", past("a caravan guard whose merchant went under", "the caravan guard"), past(
			"a bailiff's man who collected debts with a cudgel",
			"the bailiff's man"), past("a warehouse watchman who caught thieves for a share",
					"the watchman"), past("a merchant's bodyguard let go when the master died", "the bodyguard")),
	QUIET("quiet", past("a ferry hand who outgrew the river", "of the ferry"), past(
			"a drover who learned the sword on the road",
			"the drover"), past("a smith's striker who wanted more than the forge", "the striker"), past(
					"a debtor working off an old debt",
					"the debtor"), past("a pilgrims' guard with no pilgrims left", "the pilgrims' guard"));

	static final int MEMORY_YEARS = 60;

	/** Who a hand for hire was, and the byname it gives them. */
	record Past(String text, String byname) {
	}

	final String words;
	final List<Past> pasts;

	Mood(String words, Past ... pasts) {
		this.words = words;
		this.pasts = List.of(pasts);
	}

	private static Past past(String text, String byname) {
		return new Past(text, byname);
	}

	/**
	 * The moods of a province in this order: next to the wild; devastated or fought over, or struck
	 * by plague, within sixty years; restless; flourishing; quiet when none of these.
	 */
	static List<Mood> of(World w, Province p) {
		return of(w, p, w.month, IntStream.range(0, w.log.size())
				.filter(i -> w.log.events().get(i).namedProvinces().contains(p.id)).boxed().toList(), true);
	}

	/**
	 * The moods at {@code month} from the province's {@code events}; with {@code state}, from how
	 * it stands now too. A hand's past is drawn from the log's alone, which do not change later.
	 */
	static List<Mood> of(World w, Province p, int month, List<Integer> events, boolean state) {
		List<Mood> out = new ArrayList<>();
		if (Arrays.stream(p.neighbors).anyMatch(n -> w.provinces[n].wild())) {
			out.add(FRONTIER);
		}
		List<Event> recent = events.stream().map(w.log.events()::get)
				.filter(e -> e.month() <= month && e.month() >= month - MEMORY_YEARS * WorldTuning.MONTHS_PER_YEAR)
				.toList();
		if (state && p.devastation >= WorldView.Scale.DEVASTATION.thresholds[0]
				|| recent.stream().anyMatch(e -> e instanceof Event.Battle || e instanceof Event.SiegeWon)) {
			out.add(WAR_SCARRED);
		}
		if (recent.stream().anyMatch(e -> e instanceof Event.Plague)) {
			out.add(PLAGUED);
		}
		if (state && p.unrest >= WorldView.Scale.UNREST.thresholds[1]) {
			out.add(RESTLESS);
		}
		if (state && p.prosperity >= WorldView.Scale.PROSPERITY.thresholds[3]) {
			out.add(RICH);
		}
		return out.isEmpty() ? List.of(QUIET) : out;
	}

	/** The setting: the moods in words, and a crown of another people since when. */
	static List<String> setting(World w, Province p) {
		List<String> out = new ArrayList<>(of(w, p).stream().map(m -> m.words).toList());
		Realm owner = w.realm(p.owner);
		if (owner != null && owner.people != p.majority()) {
			out.add("under a foreign crown: the " + Names.people(owner.people) + " of " + owner.name + ", since year "
					+ Nature.year(Math.max(p.ownerSince, 0)));
		}
		return out;
	}

	/** The pasts of a town's hands: those of each of its moods, in order. */
	static List<Past> pasts(List<Mood> moods) {
		return moods.stream().flatMap(m -> m.pasts.stream()).toList();
	}
}
