package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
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
import se.hirt.mcp.rpg.ledger.LedgerService;

/**
 * What the game master writes, kept by its subject and a short topic of its choosing
 * (CODE-DESIGN-POLISH 3): written again, a topic's text is replaced and the earlier said; checked
 * against the world. A place or a person met is an engine row, and the note is an event tied to it
 * (AUDIT-DUPLICATES F5); a people or a person not yet met is kept in lore_flesh.
 */
final class Flesh {
	static final int MAX_CHARS = 300, MAX_TOPIC = 40;
	static final String NOTE = "NOTE", UNWRITTEN = "Nothing yet: before this is first shown or speaks, describe "
			+ "it from its nature, against no line of it (world:ACT describe {of, topic, text}).";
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

	/**
	 * Key, name, causes' months, a person's first year at twelve; its engine character or place.
	 */
	private record Subject(String key, String name, List<Integer> causes, int twelve, Long character, Long location) {
	}

	private Flesh() {
	}

	/** What is written of it by topic, then of its province's town and its people (or NONE). */
	static Map<String, Object> written(Tx tx, long cid, World w, String key, int people, int province) {
		var m = new LinkedHashMap<String, Object>(notes(tx, cid, key));
		if (m.isEmpty()) {
			m.put("none", UNWRITTEN);
		}
		var of = new LinkedHashMap<String, String>();
		Places.town(w, province).filter(t -> !t.key().equals(key)).ifPresent(t -> of.put(t.key(), t.name()));
		if (people != World.NONE) {
			of.put("people:" + people, "the " + Names.people(people));
		}
		of.forEach((at, name) -> {
			if (!notes(tx, cid, at).isEmpty()) {
				m.put("of " + name, notes(tx, cid, at));
			}
		});
		return m;
	}

	/** describe: the text is checked, then kept under its topic; what it replaces is returned. */
	static Map<String, Object> describe(Tx tx, long cid, World w, Bridge.Act act) {
		Subject s = subject(tx, cid, w, act);
		String topic = act.topic(), text = act.text();
		check(topic != null && !topic.isBlank() && topic.length() <= MAX_TOPIC, "topic",
				"topic is what the text is of, in a few words of your choosing (looks, voice, past, the well): at most "
						+ MAX_TOPIC + " characters.");
		check(text != null && !text.isBlank() && text.length() <= MAX_CHARS, "text",
				"text is what is so, at most " + MAX_CHARS + " characters.");
		check(names(w), s, text);
		String was = notes(tx, cid, s.key).get(topic);
		if (s.character != null || s.location != null) {
			LedgerService.append(tx, cid,
					new LedgerService.EventSpec(NOTE, text, s.character == null ? List.of() : List.of(s.character),
							"MINOR", "GM_ONLY", "GM", null, s.location, null,
							Map.of("subject", s.key, "topic", topic)));
		} else {
			var kept = new LinkedHashMap<String, Object>(flesh(tx, cid, s.key));
			kept.put(topic, text);
			Row row = tx.queryOne("SELECT * FROM lore_flesh WHERE campaign_id = ? AND subject = ?", cid, s.key)
					.orElse(null);
			if (row == null) {
				tx.insert("lore_flesh", Map.of("campaign_id", cid, "subject", s.key, "fields_json", Json.write(kept)));
			} else {
				tx.update("lore_flesh", row.id(),
						Map.of("fields_json", Json.write(kept), "revision", row.lng("revision") + 1));
			}
		}
		var m = new LinkedHashMap<String, Object>();
		m.put("described", s.name);
		m.put("topic", topic);
		m.put("written", text);
		if (was != null && !was.equals(text)) {
			m.put("replaced", was);
		}
		return m;
	}

	/** The subject's notes by topic, the latest of each: kept in lore_flesh, then as events. */
	private static Map<String, String> notes(Tx tx, long cid, String key) {
		var out = new LinkedHashMap<String, String>();
		flesh(tx, cid, key).forEach((topic, text) -> out.put(topic, String.valueOf(text)));
		tx.query("SELECT summary, payload_json FROM event WHERE campaign_id = ? AND type = ? AND "
				+ "json_extract(payload_json, '$.subject') = ? ORDER BY id", cid, NOTE, key)
				.forEach(r -> out.put(String.valueOf(r.map("payload_json").get("topic")), r.str("summary")));
		return out;
	}

	private static Map<String, Object> flesh(Tx tx, long cid, String key) {
		return tx.queryOne("SELECT fields_json FROM lore_flesh WHERE campaign_id = ? AND subject = ?", cid, key)
				.map(r -> r.map("fields_json")).orElse(Map.of());
	}

	/** A people by name, a place by its location:N, else a person as the views name them. */
	private static Subject subject(Tx tx, long cid, World w, Bridge.Act act) {
		String of = act.of();
		int people = IntStream.range(0, WorldTuning.PEOPLES).filter(i -> Names.people(i).equalsIgnoreCase(of))
				.findFirst().orElse(World.NONE);
		if (people != World.NONE) {
			return new Subject("people:" + people, "the " + Names.people(people), List.of(), World.NONE, null, null);
		}
		if (of != null && of.startsWith(Ref.LOCATION + ":")) {
			Place place = WorldSync.place(tx, cid, w, of);
			Nature n = place.cause() == World.NONE ? Nature.of(w, w.provinces[place.province()])
					: Nature.of(w, place, Holds.of(w, place, false).people(), List.of());
			return new Subject(place.key(), place.name(), n.causes(), World.NONE, null,
					WorldSync.bound(tx, cid).get(place.key()));
		}
		People.Who who = People.who(tx, cid, w, "of", of, act.role(), act.place());
		int born = who.local() != null ? w.month - who.local().age() * WorldTuning.MONTHS_PER_YEAR
				: who.person().birthMonth,
				twelve = Nature.year(born + Nature.CHILDHOOD_YEARS * WorldTuning.MONTHS_PER_YEAR);
		String key = who.local() != null ? who.local().worldRef() : "person:" + who.person().id;
		Long character = Stream.of(Binds.Kind.LOCAL, Binds.Kind.PERSON).flatMap(k -> Binds.all(tx, cid, k).stream())
				.filter(b -> b.worldRef().equals(key)).map(b -> Ref.id(b.engineRef(), Ref.CHARACTER)).findFirst()
				.orElse(null);
		return new Subject(key, who.said(w),
				who.local() != null ? Locals.nature(w, who.local()).causes() : Nature.of(w, who.person()).causes(),
				twelve, character, null);
	}

	/**
	 * Every capitalised word inside a sentence is part of a name the world has; every year is the
	 * year of one of the subject's causes; no coin or count of men; no one said to hold or rule.
	 */
	private static void check(Set<String> names, Subject s, String text) {
		Matcher m = WORD.matcher(text);
		while (m.find()) {
			String before = text.substring(0, m.start()).replaceAll("[\\s\"'“‘(]+$", "");
			boolean starts = before.isEmpty() || ".!?:;".indexOf(before.charAt(before.length() - 1)) >= 0;
			check(starts || !Character.isUpperCase(m.group().charAt(0)) || names.contains(m.group()), "text",
					"names '" + m.group() + "', which the world does not have.");
		}
		Set<Integer> years = new TreeSet<>(s.causes.stream().map(Nature::year).toList());
		for (Matcher y = YEAR.matcher(text); y.find();) {
			int year = Integer.parseInt(y.group(1) != null ? y.group(1) : y.group(2));
			check(years.contains(year), "text", "names the year '" + year + "', which is not the year of anything "
					+ s.name + " rests on: " + String.join(", ", years.stream().map(String::valueOf).toList()) + ".");
			check(year >= s.twelve, "text", "names the year '" + year + "', before " + s.name + " was twelve.");
		}
		refuse(COUNT.matcher(text), 0, "': sums of coin and numbers of men are the world's to say.");
		refuse(HOLDS.matcher(text), 1, "': who holds or rules what is the world's to say.");
	}

	private static void refuse(Matcher m, int group, String why) {
		boolean found = m.find();
		check(!found, "text", found ? "says '" + m.group(group) + why : "");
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

	private static void check(boolean ok, String param, String why) {
		Deeds.check(ok, param, (param.equals("text") ? "text " : "") + why);
	}
}
