# MacroMachine

A WorldPainter plugin: macros that map map values to layers and terrain, plus map tools that edit a world directly.

## Language

### Map

**Position**:
One block of the map seen from above, with one terrain height and one water depth.
_Avoid_: column

### Water

**Water depth**:
How many blocks of water or lava stand above the terrain at one position; 0 means the position is dry.
_Avoid_: water height, fluid height

**Water surface**:
The absolute height of the top of the water or lava at a wet position. A dry position has none.
_Avoid_: water level (WorldPainter's storage value, which also exists under dry land)

**Dry position**:
A position with water depth 0.
_Avoid_: dry column

**Default water level**:
The dimension-wide water surface WorldPainter gives new tiles, restores on reset and builds beaches against. Changing it moves no existing water.
_Avoid_: sea level, water height

### Documentation

**Demo**:
A sequence of steps in WorldPainter that someone performed once, in a world prepared for it, and that can be replayed on a newer version of the plugin. It is divided into sections.
_Avoid_: userflow, script, UI automation

**Democlip**:
The short film without sound, for the website, of one section of a replayed demo.
_Avoid_: doku GIF, recording (performing a demo is recorded, a democlip is filmed)

### Map tools

**Water Brush**:
The map tool that paints water with the brush, in one of four modes: Raise/Lower, Flatten, Flatten up/down or Set depth.
_Avoid_: water level tool, flood brush

**Height Brush**:
The map tool that shapes the terrain with the brush, in one of six modes: Raise/Lower, Flatten, Flatten up/down, Smooth, Mountain or Place mountain.
_Avoid_: terrain brush, Height (WorldPainter's own tool)

**Brush picker**:
The grid of WorldPainter's and the user's custom brushes that the Water Brush and Height Brush open from the brush card, the tile on the map that shows the brush in use. Both draw a brush as a mountain with a contour line every 10 blocks, as high as the picker's Height says (100% is 100 blocks, below 0 a hole). The same lines, seen from above, follow the mouse on the map.

**Raise/Lower**:
In the Height Brush, the mode that moves the terrain at each brushed position up or down from its own height, so its bumps survive. In the Water Brush, the mode that raises or lowers the water from the water surface (or terrain, if dry) under the cursor, keeping the brushed water level with that point.

**Flatten**:
The mode that pulls the terrain (Height Brush) or the water surface (Water Brush) toward the flatten target, producing a level surface.

**Flatten up/down**:
Flatten in one direction per button: the left button only raises, the right only lowers.

**Flatten target**:
The absolute height Flatten pulls toward.

**Smooth**:
The Height Brush mode that pulls the terrain at each brushed position toward the average height around it.

**Mountain**:
The Height Brush mode that raises the whole shape of the brush out of the ground, its foot where the stroke starts, or digs it in as a hole. The opposite button first takes a mountain or hole back to the ground that was there before.

**Place mountain**:
The Height Brush mode that places the brush on the map as a node, to move, turn and scale it, and with the terrain showing it as a mountain (or a hole) until it is applied or removed. Its apply strength is how many blocks it rises above the ground at its anchor, a point at the node until the user drags it elsewhere. The next one repeats the one applied last, turned and resized by as much as the brush has been since.
_Avoid_: stamp

**Transform water**:
The Height Brush setting that moves the water along with the terrain in Raise/Lower, so the water depth stays the same.

**Set depth**:
The Water Brush mode that puts the water surface a fixed water depth above the terrain at each brushed position, so the water follows the terrain; depth 0 makes the position dry.
