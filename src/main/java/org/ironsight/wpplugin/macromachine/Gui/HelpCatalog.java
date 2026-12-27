package org.ironsight.wpplugin.macromachine.Gui;

import java.awt.Frame;
import java.util.List;
import java.util.function.Supplier;
import org.ironsight.wpplugin.macromachine.Gui.HelpDialog.HelpItem;

/**
 * Central registry for tool help dialogs that are screenshotted in isolation.
 * Only tool helps (city / road / water / height / 3d) are included per
 * requirements.
 * <p>
 * Strings are duplicated here to avoid classloading heavy tool classes
 * (PathTool -> PaintOperation/WPCore) during screenshot generation, which may
 * run with a minimal classpath.
 */
public enum HelpCatalog {
    CITY("city-tool", "City Tool",
            """
                    Use the City Tool to place and edit buildings in a City Layer. Pick the City Layer in the Layer menu (or import one from a file), then click houses to select them.
                    Click the card showing the current schematic to pick another one from a grid: it becomes the type of the selected houses (or of the next house you add). The Schematics menu rotates, mirrors and randomizes them.
                    Selected houses get a transform box: drag the move handle to move them, the rotate handle to turn them (a group turns by any angle, each house facing the nearest quarter turn), the scale handles to spread them apart or pack them together. The crosshair is the pivot: drag it, click it to centre it again.

                    Undo / redo take the buildings along: each action is one undo step. Removing schematics in the layer settings clears the undo history (it asks first).
                    """,
            List.of(new HelpItem("Left click", "Select the building under the cursor"),
                    new HelpItem("Ctrl + left click",
                            "Add or remove a building from the selection; on empty map: place a new building"),
                    new HelpItem("Add (button) or double-tap Ctrl", "Every click on empty map places a new building"),
                    new HelpItem("Add random (Add dropdown)",
                            "Every new building is a random pick of the schematics ticked in the picker"),
                    new HelpItem("Shift while dragging", "Precise drag: a tenth of the mouse's speed"),
                    new HelpItem("Left-button drag on a building", "Move the selection"),
                    new HelpItem("Left-button drag on empty map", "Select buildings fully inside the drag rectangle"),
                    new HelpItem("Shift + mouse wheel", "Change the selected building type"),
                    new HelpItem("Ctrl + A", "Select all buildings"),
                    new HelpItem("Escape", "Leave add mode, else clear the selection"),
                    new HelpItem("Ctrl + C", "Copy selected buildings"),
                    new HelpItem("Ctrl + X", "Cut selected buildings"),
                    new HelpItem("Ctrl + V", "Paste buildings at the cursor"),
                    new HelpItem("Q", "Randomize selected buildings using the random options of the Add menu"),
                    new HelpItem("W/A/S/D", "Move selected buildings"),
                    new HelpItem("C",
                            "Rotate selected buildings around the selection center; in add mode or with nothing selected: the next building"),
                    new HelpItem("X",
                            "Mirror selected buildings; in add mode or with nothing selected: the next building"),
                    new HelpItem("Delete", "Delete selected buildings"))), ROAD("path-tool", "Path Tool",
                            """
                                    Use the Path Tool to connect clicked positions into a smooth path that is blended into existing terrain.
                                    New nodes start with a radius of 8 blocks (change it in the radius editor); the path is previewed on the map before applying. Use presets to start
                                    quickly, then fine-tune blending, slope and transition settings below.
                                    """,
                            List.of(new HelpItem("Ctrl + left click (empty map)",
                                    "Add a node after the last selected node (or at the end)"),
                                    new HelpItem("Double-tap Ctrl / Add button",
                                            "Add mode: left click on empty map adds nodes; Esc or double-tap to leave"),
                                    new HelpItem("Left click / drag", "Select one, box select, or move selected nodes"),
                                    new HelpItem("Ctrl + left click / drag",
                                            "Toggle node in selection, add box to selection, or move the group"),
                                    new HelpItem("Node / Segment / Path menus (top left)",
                                            "Node: randomize position, randomize radius, snap to terrain, only downhill. Segment: subdivide. Path: new path, reverse direction, apply as road / river / paint (settings dialog), help. Preview, then Apply (Enter) or Cancel (Esc); type a number for the main value, Tab for the next"),
                                    new HelpItem("Editor button (top left)",
                                            "Shows the current editor; click to pick another"),
                                    new HelpItem("Click selected node",
                                            "Cycle radius, curve strength, height and transform handles"),
                                    new HelpItem("Transform editor",
                                            "Box around the selection: drag the corner arrow to scale, the side / bottom arrows to stretch along the box, the top handle to rotate, the left handle to move (a group does not drag by its nodes; a single node does); drag the pivot (crosshair) to rotate / scale around another point, double-click it to put it back in the centre; typed numbers are degrees or the scale factor. A single node only gets the move handle"),
                                    new HelpItem("Drag radius / tangent / height handle",
                                            "Scale radius of selected nodes / change curve strength / raise or lower selected nodes"),
                                    new HelpItem("Shift while dragging",
                                            "Precise drag: nodes and handles move at 1/10 speed"),
                                    new HelpItem("Type a number (nodes selected)",
                                            "Sets radius / height above ground / curve strength of the selected nodes; - negates, / inverts; Enter or left click applies, Esc or right click cancels"),
                                    new HelpItem("New path", "Start over with six nodes across the middle of the view"),
                                    new HelpItem("Reverse direction",
                                            "Reverse node order, e.g. so a river flows the other way"),
                                    new HelpItem("Delete / Ctrl+A / Escape",
                                            "Delete selected / select all / clear selection or cancel drag"),
                                    new HelpItem("Backspace", "Delete last point on current path"),
                                    new HelpItem("Undo / redo",
                                            "Cancel any drag and clear selection before undo or redo"),
                                    new HelpItem("Apply", "Commit previewed path to terrain / paint / water"),
                                    new HelpItem("Overlays (top left)",
                                            "Toggle all overlays; the arrow lists each part with toggle / Only / All but buttons"),
                                    new HelpItem("Only downhill", "Restrict path to horizontal or downhill movement"),
                                    new HelpItem("Snap to terrain", "Force path to follow terrain height"),
                                    new HelpItem("Set paint",
                                            "Paint the road with the chosen output (terrain, layer, ...) and value"),
                                    new HelpItem("Set water", "Set the water level to the path height"),
                                    new HelpItem("Flatten road / Carve river bed",
                                            "Level the ground under a road / dig a bed under a river"),
                                    new HelpItem("Curve strength", "-1 to 2, 0 = straight lines"),
                                    new HelpItem("Limit slope", "Max vertical blocks per 16 horizontal; 0 = unlimited"),
                                    new HelpItem("Transition multiplier / profile",
                                            "Width scale and falloff shape of path edges"))), WATER("water-brush",
                                                    "Water Brush",
                                                    """
                                                            Use the Water Brush to paint water with WorldPainter's brush, radius, intensity and filter. Raise/Lower raises or lowers the water toward the surface under the cursor (the terrain, if dry), weighted by the brush; holding the button piles the water up under the brush centre. Flatten pulls the water surface to a target height; Flatten up/down only raises or only lowers it to the target. Set depth puts the water surface a set number of blocks above the terrain.
                                                            """,
                                                    List.of(new HelpItem("Left click / drag",
                                                            "Raise/Lower: raise the water from the surface under the cursor. Flatten: pull the water surface to the target. Flatten up/down: raise it to the target. Set depth: set the water to the depth above the terrain"),
                                                            new HelpItem("Right click / drag",
                                                                    "Raise/Lower: lower the water from the surface under the cursor. Flatten: nothing. Flatten up/down: lower it to the target. Set depth: remove the water, like the Sponge"),
                                                            new HelpItem("Ctrl + left click",
                                                                    "Flatten modes: pick the target (the terrain height on dry land; on water choose terrain height or water surface), turns Auto off. Set depth: pick the water depth there"),
                                                            new HelpItem("Tab / Mode menu (top left)",
                                                                    "Cycle the modes: Raise/Lower, Flatten, Flatten up/down, Set depth"),
                                                            new HelpItem("Type a number",
                                                                    "Flatten modes: the target height; Set depth: the depth (digit keys then type instead of setting WorldPainter's intensity); with Set default water level open: the new level. Enter confirms, Esc restores, a stroke keeps the typed number"),
                                                            new HelpItem("Target / Depth button",
                                                                    "Click it to type the target or the depth"),
                                                            new HelpItem("Set depth and the brush",
                                                                    "Set depth changes the positions where the brush and its filter reach more than 75 %, as WorldPainter paints layers without dithering. The intensity does not matter"),
                                                            new HelpItem("Auto",
                                                                    "On at first: each Flatten stroke takes the water surface (on dry land the terrain) where it starts as its target"),
                                                            new HelpItem("Fluid type menu",
                                                                    "Keep: water stays water, lava stays lava, new water takes the fluid where the stroke starts. Set to water / Set to lava: every position the brush leaves wet becomes that fluid"),
                                                            new HelpItem("Tool > Set default water level...",
                                                                    "Change the dimension's default water level; optionally move the water at that level along (Ctrl + Z takes back the water, not the setting)"),
                                                            new HelpItem("Brush card (top left)",
                                                                    "The brush in use, as a mountain with a contour line every 10 blocks, and from the side, with WorldPainter's radius and intensity. Height in the picker sets how high both are drawn (100% is 100 blocks, below 0 a hole), Rotation turns the brushes in the grid; neither changes how they paint. The same contour lines follow the mouse on the map and show where the brush will paint. Click it to choose another brush from a grid of WorldPainter's and your custom brushes: search by name or folder, double-click or Choose to use one"),
                                                            new HelpItem("C / Contour (toolbar)",
                                                                    "Shows or hides the brush's contour lines at the mouse. On at first. While you paint they dim to half, so the terrain shows. Orange lines and a warning at the mouse: the radius is larger than the brush's image, so painted detail gets blurry"),
                                                            new HelpItem("Tool > Trim brushes...",
                                                                    "Cuts the empty edges off the image files of your custom brushes, so a brush fills its radius and paints larger. A panel says what it does; Run starts it. It keeps the originals in the folder 'brush backups' beside WorldPainter's brushes folder. WorldPainter stretches every image to a square, so a brush longer than wide keeps some empty edge"),
                                                            new HelpItem("Ctrl + Z",
                                                                    "Takes back a whole stroke: each stroke is one undo step"),
                                                            new HelpItem("Next to the mouse",
                                                                    "The brush's detail (how many pixels of its image make one block: the more, the sharper) and its width and height in metres; the terrain height, and the water surface and depth where there is water"),
                                                            new HelpItem("Settings",
                                                                    "Mode, fluid type, target, depth and Auto stay when you switch tools, until WorldPainter closes"),
                                                            new HelpItem("Dry land",
                                                                    "Water lowered to the terrain, or set to depth 0, is removed completely, lava included"),
                                                            new HelpItem("Off the map",
                                                                    "A stroke that starts off the map beeps and paints nothing"))), HEIGHT(
                                                                            "height-brush", "Height Brush",
                                                                            """
                                                                                    Use the Height Brush to shape the terrain with WorldPainter's brush, radius, intensity and filter. It combines WorldPainter's Height, Flatten, Smooth and Raise Mountain tools: Raise/Lower moves the terrain up or down and keeps its bumps. Flatten pulls it to a target height; Flatten up/down only raises or only lowers it to the target. Smooth evens it out. Mountain raises the shape of the brush out of the ground, or digs it in as a hole; the other button takes it back.
                                                                                    """,
                                                                            List.of(new HelpItem("Left click / drag",
                                                                                    "Raise/Lower: raise the terrain. Flatten: pull it to the target. Flatten up/down: raise it to the target. Smooth: even it out. Mountain: raise a mountain"),
                                                                                    new HelpItem("Right click / drag",
                                                                                            "Raise/Lower: lower the terrain. Flatten up/down: lower it to the target. Mountain: take the mountain under the cursor back, or dig a hole. Flatten and Smooth: nothing"),
                                                                                    new HelpItem(
                                                                                            "Taking a mountain back",
                                                                                            "A right click on a mountain raised with this tool lowers it to the ground that was there before and stops; click again to dig a hole. A left click in a hole fills it the same way. The tool remembers the ground until you close the world, but not where undo or another tool changed the terrain since"),
                                                                                    new HelpItem("Place mountain",
                                                                                            "Left click places a mountain in the shape of the brush; it stays there, and the terrain already shows it. Drag it, or its handles, to move, turn and scale it (Shift: precisely); a click on its node, or Editor in the toolbar, switches to Apply strength, whose handle pulls it up or down. The brush picker works on it too. Its width and height in metres (blocks) are at the node, and above them its detail: how many pixels of the brush's image make one block. The more, the sharper; 1 is still sharp in Minecraft, even if WorldPainter's map shows single pixels, and below 1 it is orange. It keeps the radius and rotation it was placed with; changing the brush's does not resize or turn it. After Apply, the next click places the same mountain again, with its size, rotation, strength and anchor; before that click, the mouse wheel and WorldPainter's rotation resize and turn it, and Esc goes back to the brush's radius and rotation. The lines show it with one line every 10 blocks. Strength is how many blocks it rises above the ground at its anchor, up to 2000, negative for a hole; beyond the map's top or bottom it is cut off. Apply or Enter keeps it, as one undo step however long you changed it; Cancel, Esc or Ctrl + Z removes it and the terrain is as before. Until it is applied it is not saved with the world"),
                                                                                    new HelpItem("Ctrl + left click",
                                                                                            "Flatten modes: pick the target (the terrain height on dry land; on water choose terrain height or water surface), turns Auto off"),
                                                                                    new HelpItem(
                                                                                            "Tab / Mode menu (top left)",
                                                                                            "Cycle the modes: Raise/Lower, Flatten, Flatten up/down, Smooth, Mountain, Place mountain"),
                                                                                    new HelpItem("Type a number",
                                                                                            "Flatten modes: the target height, decimals allowed (digit keys then type instead of setting WorldPainter's intensity). Enter confirms, Esc restores, a stroke keeps the typed number. Place mountain: its strength in blocks; press - after the digits for a hole, since - alone makes the brush smaller"),
                                                                                    new HelpItem("Target button",
                                                                                            "Click it to type the target"),
                                                                                    new HelpItem("Auto",
                                                                                            "On at first: each Flatten stroke takes the terrain height where it starts as its target. A stroke that starts off the map flattens to Y 42, the floor of the endless ocean WorldPainter can put around a map"),
                                                                                    new HelpItem("Tool > Apply theme",
                                                                                            "Off at first: paint the brushed positions with the terrain and layers the dimension's theme has for their new height, over what is there"),
                                                                                    new HelpItem(
                                                                                            "Raise from bottom / Add to terrain",
                                                                                            "Place mountain only, a button in the toolbar that switches between the two. Raise from bottom, on at first: it rises from the ground at its anchor, as in Mountain, and hills lower than it disappear in it. The anchor is the crosshair below the node: drag it to a valley or a hill to rise from the ground there; it travels with the mountain, and a double click puts it back at the node. Add to terrain: its height is added to the terrain, as in Raise/Lower, so hills below it stay on it"),
                                                                                    new HelpItem(
                                                                                            "Tool > Transform water",
                                                                                            "Raise/Lower only, off at first: water and lava move along with the terrain, so their depth stays the same and dry land stays dry. Off: the water surface stays where it is"),
                                                                                    new HelpItem("Next to the mouse",
                                                                                            "The brush's detail (how many pixels of its image make one block: the more, the sharper) and its width and height in metres; the terrain height, the most the running stroke has raised or lowered the terrain anywhere (Max), the slope, and the water depth where there is water."),
                                                                                    new HelpItem("Edge of the map",
                                                                                            "A stroke may start off the map; it paints where the brush overlaps the map. In Mountain, a right click with the cursor off the map digs down to the bottom of the world"),
                                                                                    new HelpItem(
                                                                                            "Brush card (top left)",
                                                                                            "The brush in use, as a mountain with a contour line every 10 blocks, and from the side, with WorldPainter's radius and intensity. Height in the picker sets how high both are drawn (100% is 100 blocks, below 0 a hole), Rotation turns the brushes in the grid; neither changes how they paint. The same contour lines follow the mouse on the map and show where the brush will paint. Click it to choose another brush from a grid of WorldPainter's and your custom brushes: search by name or folder, double-click or Choose to use one"),
                                                                                    new HelpItem(
                                                                                            "C / Contour (toolbar)",
                                                                                            "Shows or hides the brush's contour lines at the mouse. On at first. While you paint they dim to half, so the terrain shows. Orange lines and a warning at the mouse: the radius is larger than the brush's image, so painted detail gets blurry"),
                                                                                    new HelpItem(
                                                                                            "Tool > Trim brushes...",
                                                                                            "Cuts the empty edges off the image files of your custom brushes, so a brush fills its radius and paints larger. A panel says what it does; Run starts it. It keeps the originals in the folder 'brush backups' beside WorldPainter's brushes folder. WorldPainter stretches every image to a square, so a brush longer than wide keeps some empty edge"),
                                                                                    new HelpItem("Ctrl + Z",
                                                                                            "Takes back a whole stroke: each stroke is one undo step"),
                                                                                    new HelpItem("Settings",
                                                                                            "Mode, target, Auto and the tool settings stay when you switch tools, until WorldPainter closes"))), THREE_D(
                                                                                                    "3d-preview",
                                                                                                    RendererKeyBindingsPanel.HELP_TITLE,
                                                                                                    RendererKeyBindingsPanel.HELP_EXPLANATION,
                                                                                                    RendererKeyBindingsPanel::getHelpItems);

    private final String fileName;
    private final String title;
    private final String explanation;
    private final Supplier<List<HelpItem>> itemsSupplier;

    HelpCatalog(String fileName, String title, String explanation, List<HelpItem> items) {
        this(fileName, title, explanation, () -> items);
    }

    HelpCatalog(String fileName, String title, String explanation, Supplier<List<HelpItem>> itemsSupplier) {
        this.fileName = fileName;
        this.title = title;
        this.explanation = explanation;
        this.itemsSupplier = itemsSupplier;
    }

    public String getFileName() {
        return fileName + ".png";
    }

    public HelpDialog createDialog(Frame owner) {
        return new HelpDialog(owner, title, explanation, itemsSupplier.get());
    }

    public List<HelpItem> getHelpItems() {
        return itemsSupplier.get();
    }

    public String getTitle() {
        return title;
    }
}
