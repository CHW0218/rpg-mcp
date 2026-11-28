package lore.ground;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import lore.strategic.model.Army;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.SeededDice;
import lore.strategic.model.SiegeProgress;
import lore.strategic.model.Site;
import lore.strategic.model.SiteKind;
import lore.strategic.model.Terrain;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import org.junit.jupiter.api.Test;

class GroundTest {
	private final World w = new World(0, new SeededDice(0), World.NONE);

	GroundTest() {
		w.month = 0;
		for (Province p : w.provinces) {
			p.name = "P" + p.id;
			p.prosperity = 5;
			p.peoples[0] = WorldTuning.SHARE_TOTAL;
		}
	}

	@Test
	void placesAreTheTownTheFortAndTheSitesWithKeysThatDoNotShift() {
		Province p = w.provinces[0];
		p.fort = 2;
		p.addSite(new Site(SiteKind.RUIN, 2, 3, 5));
		p.addSite(new Site(SiteKind.LAIR, 1, 4, 7));
		assertEquals(List.of(new Place("p0/town", PlaceKind.TOWN, 0, "P0", 5, 0, World.NONE),
				new Place("p0/fort", PlaceKind.FORT, 0, "Fort of P0", 2, 0, World.NONE),
				new Place("p0/site5", PlaceKind.RUIN, 0, "Ruins of P0", 2, 3, 5),
				new Place("p0/site7", PlaceKind.LAIR, 0, "Lair of P0", 1, 4, 7)), Ground.places(w, 0));

		p.sites.remove(0);
		p.addSite(new Site(SiteKind.PLAGUE_VILLAGE, 1, 9, 9));
		assertEquals(List.of("p0/town", "p0/fort", "p0/site7", "p0/site9"),
				Ground.places(w, 0).stream().map(Place::key).toList());

		w.provinces[1].peoples[0] = 0;
		w.provinces[1].peoples[WorldTuning.WILD_PEOPLE] = WorldTuning.SHARE_TOTAL;
		assertEquals(List.of(), Ground.places(w, 1), "the deep wild has no town");
	}

	@Test
	void routesJoinEveryNeighbouringPairWithDaysByTerrain() {
		w.provinces[1].terrain = Terrain.HILLS;
		w.provinces[8].terrain = Terrain.MOUNTAINS;
		w.provinces[9].terrain = Terrain.MOUNTAINS;
		List<Route> routes = Ground.routes(w);
		assertEquals(7 * 6 + 8 * 5, routes.size());
		assertEquals(new Route(0, 1, 3), routes.get(0));
		assertEquals(new Route(0, 8, 4), routes.get(1));
		assertEquals(new Route(1, 9, 5), routes.get(3));
		assertEquals(new Route(2, 3, 2), routes.get(4));
	}

	@Test
	void bandsSayWhatEachArmyIsDoing() {
		Realm home = w.newRealm(RealmKind.KINGDOM, 0);
		Realm enemy = w.newRealm(RealmKind.KINGDOM, 0);
		Realm horde = w.newRealm(RealmKind.HORDE, WorldTuning.WILD_PEOPLE);
		w.provinces[0].owner = home.id;
		w.provinces[0].controller = enemy.id;
		w.provinces[0].siege = new SiegeProgress(horde.id);
		w.addArmy(home.id, 100, 0).leader = w.newPerson(0, 30).id;
		w.person(0).name = "Ada";
		w.addArmy(enemy.id, 200, 0);
		Army marching = w.addArmy(enemy.id, 300, 0);
		marching.orderTo(2);
		w.addArmy(horde.id, 400, 0);
		w.addArmy(horde.id, 500, 1);
		w.addArmy(enemy.id, 600, 1);
		assertEquals(List.of(new Band(home.id, 0, 0, 100, "Ada", "garrison"),
				new Band(enemy.id, 1, 0, 200, "", "holding"), new Band(enemy.id, 2, 0, 300, "", "marching to P2"),
				new Band(horde.id, 3, 0, 400, "", "besieging")), Ground.bands(w, 0));
		assertEquals(List.of("raiding", "idle"), Ground.bands(w, 1).stream().map(Band::doing).toList());
	}
}
