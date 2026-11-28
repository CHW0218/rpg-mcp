package lore.strategic.report;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import lore.strategic.model.Event;
import lore.strategic.model.Grid;
import lore.strategic.model.Law;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.Stats;
import lore.strategic.model.Trait;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.model.YearSample;
import lore.strategic.shared.Persons;

/** The measurements of spec 13: sampling during a run and the per-run results. */
public final class Measures {
	private Measures() {
	}

	/** Tick step 10: counts realm-months, and at each year's end takes the yearly samples. */
	public static void sample(World w) {
		Stats s = w.stats;
		int landed = w.landed().size();
		s.landedRealmMonths += landed;
		for (Realm r : w.landed()) {
			Persons.temper(w, r).forEach(t -> s.temperMonths[t.ordinal()]++);
		}
		if (w.monthOfYear() != WorldTuning.MONTHS_PER_YEAR) {
			return;
		}
		s.livingMin = Math.min(s.livingMin, landed);
		s.livingMax = Math.max(s.livingMax, landed);
		int devastated = 0;
		for (Province p : w.provinces) {
			if (p.devastation >= WorldTuning.DEVASTATION_HIGH) {
				devastated++;
			}
		}
		s.devastatedShareSum += (double) devastated / Grid.SIZE;
		for (Realm r : w.landed()) {
			s.stepYears[r.step]++;
		}
		int[] size = new int[w.realms.size()];
		int held = 0;
		for (Province p : w.provinces) {
			if (p.owner != World.NONE && w.realm(p.owner).kind.landed()) {
				held++;
				s.largestRealmSize = Math.max(s.largestRealmSize, ++size[p.owner]);
			}
		}
		s.meanRealmSizeSum += landed == 0 ? 0 : (double) held / landed;
		s.yearlySamples++;
		s.years.add(Series.sample(w));
		if (w.year() % WorldTuning.TURNOVER_YEARS == 0) {
			s.recordOwners(w.year(), w.provinces);
		}
	}

	/** The run's measurements, in the order of the spec's table. Shares are in percent. */
	public static List<Measurement> of(World w) {
		Stats s = w.stats;
		double years = (double) (w.month + 1) / WorldTuning.MONTHS_PER_YEAR;
		List<Measurement> out = new ArrayList<>();
		out.add(measure("wars started per decade", s.warsStarted * WorldTuning.DECADE_YEARS / years,
				WorldTuning.TARGET_WARS_PER_DECADE));
		for (Map.Entry<Integer, int[]> e : s.owners.entrySet()) {
			int[] before = s.owners.get(e.getKey() - WorldTuning.TURNOVER_YEARS);
			if (before != null) {
				String name = "owner changed, year " + (e.getKey() - WorldTuning.TURNOVER_YEARS) + " to " + e.getKey()
						+ " (%)";
				out.add(percent(name, changed(before, e.getValue()), WorldTuning.TARGET_TURNOVER));
			}
		}
		out.add(measure("realms destroyed per century", s.landedDestroyed * WorldTuning.CENTURY_YEARS / years,
				WorldTuning.TARGET_DESTROYED_PER_CENTURY));
		out.add(measure("realms founded per century", s.landedFounded * WorldTuning.CENTURY_YEARS / years,
				WorldTuning.TARGET_FOUNDED_PER_CENTURY));
		out.add(measure("living realms, lowest yearly sample", s.livingMin, WorldTuning.TARGET_LIVING_REALMS));
		out.add(measure("living realms, highest yearly sample", s.livingMax, WorldTuning.TARGET_LIVING_REALMS));
		out.add(percent("largest realm's share of owned provinces (%)", largestShare(w),
				WorldTuning.TARGET_LARGEST_SHARE));
		out.add(percent("provinces with devastation >= 50, yearly mean (%)",
				s.yearlySamples == 0 ? 0 : s.devastatedShareSum / s.yearlySamples,
				WorldTuning.TARGET_DEVASTATED_SHARE));
		double realmCenturies = (double) s.landedRealmMonths
				/ (WorldTuning.CENTURY_YEARS * WorldTuning.MONTHS_PER_YEAR);
		out.add(measure("rulers per realm per century", realmCenturies == 0 ? 0 : s.rulers / realmCenturies,
				WorldTuning.TARGET_RULERS_PER_CENTURY));
		int sites = 0;
		int unowned = 0;
		for (Province p : w.provinces) {
			sites += p.sites.size();
			unowned += p.owner == World.NONE ? 1 : 0;
		}
		out.add(measure("sites per province", (double) sites / Grid.SIZE, WorldTuning.TARGET_SITES_PER_PROVINCE));
		out.add(percent("unowned provinces (%)", (double) unowned / Grid.SIZE, WorldTuning.TARGET_UNOWNED_SHARE));
		out.add(measure("risings per century", s.risings * WorldTuning.CENTURY_YEARS / years,
				WorldTuning.TARGET_RISINGS_PER_CENTURY));
		out.add(measure("bankruptcies per century", s.bankruptcies * WorldTuning.CENTURY_YEARS / years,
				WorldTuning.TARGET_BANKRUPTCIES_PER_CENTURY));
		people(w, years, out);
		return out;
	}

	/** The measures of stage 1 spec b.11 and c.5, which have no target. */
	private static void people(World w, double years, List<Measurement> out) {
		Stats s = w.stats;
		double century = WorldTuning.CENTURY_YEARS / years;
		out.add(untargeted("rulers' deaths per century", s.rulerDeaths * century));
		out.add(untargeted("pretenders per century", s.pretenders * century));
		out.add(untargeted("coups per century", s.coups * century));
		out.add(untargeted("civil wars won by the pretender per century", s.usurpations * century));
		out.add(untargeted("civil wars won by the crown per century", s.pretendersFell * century));
		out.add(untargeted("civil wars ended in partition per century", s.partitions * century));
		for (Law law : Law.values()) {
			int i = law.ordinal();
			out.add(untargeted(law + ": realm-years in civil war (%)",
					s.lawMonths[i] == 0 ? 0 : WorldTuning.PERCENT * s.civilWarMonths[i] / s.lawMonths[i]));
			out.add(untargeted(law + ": mean reign (years)",
					s.reigns[i] == 0 ? 0 : (double) s.reignMonths[i] / s.reigns[i] / WorldTuning.MONTHS_PER_YEAR));
			out.add(untargeted(law + ": reigns ended by deposition (%)",
					s.reigns[i] == 0 ? 0 : WorldTuning.PERCENT * s.deposed[i] / s.reigns[i]));
		}
		out.add(untargeted("realm size, yearly mean (provinces)",
				s.yearlySamples == 0 ? 0 : s.meanRealmSizeSum / s.yearlySamples));
		out.add(untargeted("largest realm size (provinces)", s.largestRealmSize));
		double peak = s.years.stream().mapToDouble(YearSample::largestShare).max().orElse(0);
		out.add(untargeted("largest realm's share at its peak (%)", WorldTuning.PERCENT * peak));
		for (int i = 0; i < s.rolls.length; i++) {
			String roll = i == 0 ? "rolls at a ruler's death" : "rolls while uneasy";
			out.add(untargeted(roll + ", made", s.rolls[i]));
			out.add(untargeted(roll + ", fired", s.fired[i]));
		}
		long realmYears = Arrays.stream(s.stepYears).sum();
		for (int step = WorldTuning.STEP_MIN; step <= WorldTuning.STEP_MAX; step++) {
			out.add(untargeted("realm-years at step " + step + " (%)",
					realmYears == 0 ? 0 : WorldTuning.PERCENT * s.stepYears[step] / realmYears));
		}
		out.add(untargeted("edge losses per century", s.edgeLosses * century));
		out.add(untargeted("fallings-apart per century", s.fallingsApart * century));
		out.add(untargeted("lairs formed per century", count(w, e -> e instanceof Event.LairFormed) * century));
		out.add(untargeted("lairs cleared per century", count(w, e -> e instanceof Event.LairCleared) * century));
		out.add(untargeted("hordes arrived per century", count(w, e -> e instanceof Event.Incursion) * century));
		out.add(untargeted("hordes broken per century", count(w, e -> e instanceof Event.HordeBroken) * century));
		out.add(untargeted("hordes settled per century", count(w, e -> e instanceof Event.HordeSettled) * century));
		out.add(untargeted("realms founded by companies per century",
				count(w, e -> e instanceof Event.RealmFounded x && x.company() != World.NONE) * century));
		out.add(untargeted("exiles who returned per century", s.exilesReturned * century));
		for (TroubleKind kind : TroubleKind.values()) {
			out.add(untargeted("troubles begun per century, " + kind.name().toLowerCase(),
					count(w, e -> e instanceof Event.TroubleBegan x && x.kind() == kind) * century));
		}
		out.add(untargeted("troubles standing, yearly mean", troublesStanding(w)));
		temper(s, out);
	}

	/** Design stage 9, 5.3: what rulers did by temper, and the share of each trait among rulers. */
	private static void temper(Stats s, List<Measurement> out) {
		for (Trait t : List.of(Trait.BOLD, Trait.CAUTIOUS)) {
			out.add(untargeted("wars declared per 100 realm-years, " + t, perCentury(s.warsUnder, s.temperMonths, t)));
		}
		for (Trait t : List.of(Trait.TRUSTING, Trait.SUSPICIOUS)) {
			out.add(untargeted("alliances per 100 realm-years, " + t, perCentury(s.alliancesUnder, s.temperMonths, t)));
		}
		for (int people = 0; people < WorldTuning.WILD_PEOPLE; people++) {
			for (Trait t : Trait.values()) {
				int rulers = s.rulersOf[people];
				out.add(untargeted("people " + people + ": rulers " + t + " (%)",
						rulers == 0 ? 0 : WorldTuning.PERCENT * s.rulerTraits[people][t.ordinal()] / rulers));
			}
		}
	}

	private static double perCentury(int[] count, long[] months, Trait t) {
		long m = months[t.ordinal()];
		return m == 0 ? 0 : count[t.ordinal()] * WorldTuning.CENTURY_YEARS * WorldTuning.MONTHS_PER_YEAR / (double) m;
	}

	/** The troubles standing at each year's end, from the events, averaged over the years. */
	private static double troublesStanding(World w) {
		int[] change = new int[w.year()];
		for (Event e : w.log.events()) {
			int sign = e instanceof Event.TroubleBegan ? 1 : e instanceof Event.TroubleEnded ? -1 : 0;
			change[Math.max(e.month(), 0) / WorldTuning.MONTHS_PER_YEAR] += sign;
		}
		double sum = 0;
		int standing = 0;
		for (int c : change) {
			standing += c;
			sum += standing;
		}
		return sum / change.length;
	}

	private static long count(World w, Predicate<Event> which) {
		return w.log.events().stream().filter(which).count();
	}

	private static Measurement untargeted(String name, double value) {
		return measure(name, value, WorldTuning.NO_TARGET);
	}

	private static Measurement measure(String name, double value, double[] target) {
		return new Measurement(name, value, target[0], target[1]);
	}

	private static Measurement percent(String name, double share, double[] target) {
		return new Measurement(name, share * WorldTuning.PERCENT, target[0] * WorldTuning.PERCENT,
				target[1] * WorldTuning.PERCENT);
	}

	private static double changed(int[] before, int[] after) {
		int changed = 0;
		for (int i = 0; i < before.length; i++) {
			changed += before[i] != after[i] ? 1 : 0;
		}
		return (double) changed / before.length;
	}

	/** The largest realm's share of all owned provinces; zero if none is owned. */
	static double largestShare(World w) {
		int[] count = new int[w.realms.size()];
		int owned = 0;
		int largest = 0;
		for (Province p : w.provinces) {
			if (p.owner != World.NONE) {
				owned++;
				largest = Math.max(largest, ++count[p.owner]);
			}
		}
		return owned == 0 ? 0 : (double) largest / owned;
	}
}
