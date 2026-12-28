# Eingebauter Filter „Filter: Except on biome“ sperrt nichts

Status: offen

Der Filter soll alle Blöcke des gewählten Bioms sperren (voreingestellt: Ebenen) und den Rest durchlassen. Frisch eingefügt lässt er alles durch.

**Ursache:** `MacroDesigner.getDefaultFiltersAndEmptyAction()` setzt den gesperrten Punkt in der falschen Liste: `allBiomesBlocked[1] = ... BLOCK_VALUE` statt `allBiomesPass[1] = ... BLOCK_VALUE`. „Filter: Only on biome“ ist nicht betroffen, weil `MappingAction` seine Punkte beim Anlegen kopiert.

**Fertig, wenn:**
- der neu eingefügte Filter Ebenen sperrt und alle anderen Biome durchlässt
- ein Test das für „Only on biome“ und „Except on biome“ prüft

Bereits eingefügte Filter in Makros von Nutzern bleiben, wie sie gespeichert sind.
