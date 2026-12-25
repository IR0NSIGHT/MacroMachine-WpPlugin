# MacroMachine

A WorldPainter plugin: macros that map map values to layers and terrain, plus map tools that edit a world directly.

## Language

### Water

**Water depth**:
How many blocks of water or lava stand above the terrain in one column; 0 means the column is dry.
_Avoid_: water height, fluid height

**Water surface**:
The absolute height of the top of the water or lava in a wet column. A dry column has none.
_Avoid_: water level (WorldPainter's storage value, which also exists under dry land)

**Dry column**:
A column with water depth 0.

**Default water level**:
The dimension-wide water surface WorldPainter gives new tiles, restores on reset and builds beaches against. Changing it moves no existing water.
_Avoid_: sea level, water height

### Map tools

**Water Brush**:
The map tool that paints water with the brush, in one of four modes: Raise/Lower, Flatten, Flatten up/down or Set depth.
_Avoid_: water level tool, flood brush

**Raise/Lower**:
The Water Brush mode that raises or lowers the water from the water surface (or terrain, if dry) under the cursor, keeping the brushed water level with that point.

**Flatten**:
The Water Brush mode that pulls the water surface toward the flatten target, producing a level surface regardless of the terrain.

**Flatten up/down**:
The Water Brush mode that pulls the water surface to the flatten target in one direction per button: the left button only raises, the right only lowers.

**Flatten target**:
The absolute height Flatten pulls the water surface toward.

**Set depth**:
The Water Brush mode that puts the water surface a fixed water depth above each brushed column's terrain, so the water follows the terrain; depth 0 makes the column dry.
