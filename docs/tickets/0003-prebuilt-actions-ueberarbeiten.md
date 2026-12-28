# Eingebaute Aktionen überarbeiten

Status: offen

Die eingebauten Aktionen (Hinzufügen im Makro-Editor, Filter „Standard“) einmal ganz durchsehen: Tun sie, was Name und Beschreibung sagen, und sind es die richtigen?

Sie stehen fest im Code: `MacroDesigner.getDefaultFiltersAndEmptyAction()`, 15 Filter, „Apply: Grass“ und eine leere Aktion.

**Aufgefallen:**
- „Filter: Except on biome“ sperrt nichts (Ticket 0002).
- „Filter: Reset“ und „Filter: Reset, allow all“ tun dasselbe.
- „Apply: Grass“ ist die einzige Aktion, die etwas aufträgt. Alle anderen sind Filter.
- Die Schreibweise der Namen ist uneinheitlich: „Only On Water“, „Below height“, „Only on biome“.
- Für Annotationen gibt es nur „Only On Annotations Cyan“, kein Gegenstück „Except“.
- Kein Test prüft, ob ein Filter das Richtige durchlässt. Beschreibungen von „Only on terrain“ und „Except on terrain“ waren dadurch unbemerkt vertauscht (inzwischen korrigiert).

**Zu entscheiden:**
- Welche Aktionen sollen dazukommen oder wegfallen?
- Verhältnis zu `DefaultActions.json` und `DefaultMacros.json`, dem zweiten Satz mitgelieferter Aktionen und Makros: Dort stehen teils gleichnamige Filter, manche mehrfach.

**Fertig, wenn:**
- jede eingebaute Aktion tut, was Name und Beschreibung sagen, und ein Test das prüft
- es keine doppelten gibt und die Namen einheitlich geschrieben sind

Die Namen bleiben in allen Sprachen englisch, die Beschreibungen werden übersetzt.
