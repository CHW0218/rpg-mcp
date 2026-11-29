package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lore.ground.Ground;
import lore.ground.Place;
import lore.strategic.model.Province;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Names;
import lore.strategic.troubles.Troubles;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.session.Calendar;

/**
 * What the game master writes of a person, a place or a people, once, checked against the world and
 * kept (code design nature, section 4; stage 9, section 3).
 */
final class Flesh {
	static final int MAX_CHARS = 300;
	static final String UNWRITTEN = "Nothing yet: before this is first shown or speaks, describe it once from its "
			+ "nature, against no line of it (world:ACT describe).";
	private static final Pattern WORD = Pattern.compile("[A-Za-z][\\w'-]*");
	/**
	 * "year 192", "Y192", "after 192" and the like, "第1年", and "192年" (but "5年", five years): the
	 * play-test's Chinese years were never checked.
	 */
	private static final Pattern YEAR = Pattern.compile("(?:\\b[Yy]ear |\\bY|\\b(?:in|after|before|since|until) )"
			+ "(\\d+)\\b(?! ?(?:days?|weeks?|months?|years?|winters?|summers?)\\b)|(?:第|(?<!\\d)(?=\\d{3}))(\\d+)年");
	private static final Pattern COUNT = Pattern.compile("\\b(?:\\d+|a hundred|hundreds|a thousand|thousands)"
			+ " (?:gp|gold|silver|copper|coins?|crowns|marks|men|soldiers|spears|swords|riders|warriors)\\b");
	private static final Pattern HOLDS = Pattern.compile(
			"\\b(rules|ruled|reigns|holds|held|owns|owned|lord|lady|king|queen|master) (?:of |over )?(?:the )?[A-Z]");
	/** Words of the language that may stand capitalised inside a sentence; the months are added. */
	private static final Set<String> COMMON = Set.of("I", "Old", "House", "Kingdom", "City", "Company");

	/** The fields of each kind of subject, in the order of {@link Written}. */
	enum Field {
		LOOKS, VOICE, SAMPLE, PAST, TIE, MATTER, SOUNDS_AND_SMELLS, KNOWN_FOR, GREETING, SAYING, CUSTOM, SPEECH;

		static final Set<Field> PERSON = EnumSet.of(LOOKS, VOICE, SAMPLE, PAST, TIE, MATTER),
				PLACE = EnumSet.of(LOOKS, SOUNDS_AND_SMELLS, KNOWN_FOR, MATTER),
				PEOPLE = EnumSet.of(GREETING, SAYING, CUSTOM, SPEECH);

		String key() {
			return name().toLowerCase();
		}
	}

	/**
	 * Its key in lore_flesh, its name, its fields, the months of its causes, and for a person the
	 * first year they are twelve in (else NONE).
	 */
	private record Subject(String key, String name, Set<Field> fields, List<Integer> causes, int twelve) {
	}

	private Flesh() {
	}

	/** What was written of the subject, and of {@code people} if not NONE; or that nothing was. */
	static Map<String, Object> written(Tx tx, long cid, String key, int people) {
		var m = new LinkedHashMap<String, Object>(fields(tx, cid, key));
		if (m.isEmpty()) {
			m.put("none", UNWRITTEN);
		}
		Map<String, Object> theirs = people == World.NONE ? Map.of() : fields(tx, cid, "people:" + people);
		if (!theirs.isEmpty()) {
			m.put("their_people", theirs);
		}
		return m;
	}

	/** describe: each field given is checked, then kept; a filled field is not written again. */
	static Map<String, Object> describe(Tx tx, long cid, World w, Bridge.Act act) {
		Subject s = subject(tx, cid, w, act);
		Map<String, Object> kept = new LinkedHashMap<>(fields(tx, cid, s.key));
		var add = new LinkedHashMap<String, Object>();
		List<String> given = act.written() == null ? List.of() : act.written().values();
		Set<String> names = names(w);
		for (Field f : Field.values()) {
			String text = given.isEmpty() ? null : given.get(f.ordinal());
			if (text == null) {
				continue;
			}
			check(s.fields.contains(f), f, "is not a field of " + s.name + "; it takes "
					+ String.join(", ", s.fields.stream().map(Field::key).toList()) + ".");
			check(!kept.containsKey(f.key()), f,
					"is already written of " + s.name + ": it is added to, never rewritten.");
			check(text.length() <= MAX_CHARS, f, "is longer than " + MAX_CHARS + " characters.");
			check(names, s, f, text);
			add.put(f.key(), text);
		}
		check(!add.isEmpty(), null, "describe " + s.name + " with one or more of "
				+ String.join(", ", s.fields.stream().map(Field::key).toList()) + ".");
		kept.putAll(add);
		Row row = tx.queryOne("SELECT * FROM lore_flesh WHERE campaign_id = ? AND subject = ?", cid, s.key)
				.orElse(null);
		if (row == null) {
			tx.insert("lore_flesh", Map.of("campaign_id", cid, "subject", s.key, "fields_json", Json.write(kept)));
		} else {
			tx.update("lore_flesh", row.id(),
					Map.of("fields_json", Json.write(kept), "revision", row.lng("revision") + 1));
		}
		var m = new LinkedHashMap<String, Object>();
		m.put("described", s.name);
		m.put("written", kept);
		return m;
	}

	private static Map<String, Object> fields(Tx tx, long cid, String key) {
		return tx.queryOne("SELECT fields_json FROM lore_flesh WHERE campaign_id = ? AND subject = ?", cid, key)
				.map(r -> r.map("fields_json")).orElse(Map.of());
	}

	/** A people by name, a place by its location:N, else a person as the views name them. */
	private static Subject subject(Tx tx, long cid, World w, Bridge.Act act) {
		String of = act.of();
		int people = IntStream.range(0, WorldTuning.PEOPLES).filter(i -> Names.people(i).equalsIgnoreCase(of))
				.findFirst().orElse(World.NONE);
		if (people != World.NONE) {
			return new Subject("people:" + people, "the " + Names.people(people), Field.PEOPLE, List.of(), World.NONE);
		}
		if (of != null && of.startsWith(Ref.LOCATION + ":")) {
			Place place = WorldSync.place(tx, cid, w, of);
			Nature n = place.cause() == World.NONE ? Nature.of(w, w.provinces[place.province()])
					: Nature.of(w, place, Holds.of(w, place, false).people(), List.of());
			return new Subject(place.key(), place.name(), Field.PLACE, n.causes(), World.NONE);
		}
		People.Who who = People.who(tx, cid, w, "of", of, act.role(), act.place());
		int born = who.local() != null ? w.month - who.local().age() * WorldTuning.MONTHS_PER_YEAR
				: who.person().birthMonth,
				twelve = Nature.year(born + Nature.CHILDHOOD_YEARS * WorldTuning.MONTHS_PER_YEAR);
		return who.local() != null
				? new Subject(who.local().worldRef(), who.said(w), Field.PERSON, Locals.nature(w, who.local()).causes(),
						twelve)
				: new Subject("person:" + who.person().id, who.said(w), Field.PERSON,
						Nature.of(w, who.person()).causes(), twelve);
	}

	/**
	 * Every capitalised word inside a sentence is part of a name the world has; every year is the
	 * year of one of the subject's causes; no coin or count of men; no one said to hold or rule.
	 */
	private static void check(Set<String> names, Subject s, Field f, String text) {
		Matcher m = WORD.matcher(text);
		while (m.find()) {
			String before = text.substring(0, m.start()).replaceAll("[\\s\"'“‘(]+$", "");
			boolean starts = before.isEmpty() || ".!?:;".indexOf(before.charAt(before.length() - 1)) >= 0;
			check(starts || !Character.isUpperCase(m.group().charAt(0)) || names.contains(m.group()), f,
					"names '" + m.group() + "', which the world does not have.");
		}
		Set<Integer> years = new TreeSet<>(s.causes.stream().map(Nature::year).toList());
		for (Matcher y = YEAR.matcher(text); y.find();) {
			int year = Integer.parseInt(y.group(1) != null ? y.group(1) : y.group(2));
			check(years.contains(year), f, "names the year '" + year + "', which is not the year of anything " + s.name
					+ " rests on: " + String.join(", ", years.stream().map(String::valueOf).toList()) + ".");
			check(year >= s.twelve, f, "names the year '" + year + "', before " + s.name + " was twelve.");
		}
		refuse(COUNT.matcher(text), 0, f, "': sums of coin and numbers of men are the world's to say.");
		refuse(HOLDS.matcher(text), 1, f, "': who holds or rules what is the world's to say.");
	}

	private static void refuse(Matcher m, int group, Field f, String why) {
		boolean found = m.find();
		check(!found, f, found ? "says '" + m.group(group) + why : "");
	}

	/** Each word of the name of every person, house, realm, town and people. */
	private static Set<String> names(World w) {
		List<String> all = new ArrayList<>(List.of(String.join(" ", COMMON)));
		all.addAll(Calendar.MONTHS);
		w.persons.forEach(p -> all.add(p.name));
		w.houses.forEach(h -> all.add(h.name()));
		w.realms.forEach(r -> all.addAll(List.of(r.name, r.formerName)));
		Arrays.stream(w.provinces).forEach(p -> all.add(p.name));
		IntStream.range(0, WorldTuning.PEOPLES).forEach(i -> all.add(Names.people(i)));
		Locals.all(w).forEach(l -> all.add(l.name()));
		// The names the world's own sentences give: a feud's houses, a band's leader, a place.
		for (Province p : w.provinces) {
			Troubles.of(p).forEach(t -> all.add(Dens.of(w, p, t).foes()));
			Ground.places(w, p.id).forEach(x -> all.add(x.name()));
		}
		return new TreeSet<>(all.stream().flatMap(n -> Stream.of(n.split("[^\\p{L}\\p{N}'-]+"))).toList());
	}

	private static void check(boolean ok, Field f, String why) {
		Deeds.check(ok, f == null ? "of" : f.key(), (f == null ? "" : f.key() + " ") + why);
	}
}
