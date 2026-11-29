package lore.strategic;

import java.util.List;
import lore.strategic.companies.CompaniesModule;
import lore.strategic.diplomacy.DiplomacyModule;
import lore.strategic.economy.EconomyModule;
import lore.strategic.kernel.Module;
import lore.strategic.legends.LegendsModule;
import lore.strategic.people.PeopleModule;
import lore.strategic.provinces.ProvincesModule;
import lore.strategic.strategy.StrategyModule;
import lore.strategic.troubles.TroublesModule;
import lore.strategic.war.WarModule;
import lore.strategic.wild.WildModule;

/** The modules of the simulation. Their order is part of the world's determinism. */
public final class Modules {
	private Modules() {
	}

	public static List<Module> standard() {
		return List.of(new EconomyModule(), new ProvincesModule(), new TroublesModule(), new DiplomacyModule(),
				new StrategyModule(), new WarModule(), new CompaniesModule(), new WildModule(), new LegendsModule(),
				new PeopleModule());
	}
}
