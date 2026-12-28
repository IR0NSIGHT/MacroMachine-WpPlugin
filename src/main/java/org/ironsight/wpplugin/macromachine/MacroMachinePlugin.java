package org.ironsight.wpplugin.macromachine;

import static org.ironsight.wpplugin.macromachine.Version.VERSION;

import java.util.ArrayList;
import java.util.List;
import org.ironsight.wpplugin.macromachine.Layers.CityBuilder.CityEditToolOperation;
import org.ironsight.wpplugin.macromachine.Layers.CityBuilder.CityLayer;
import org.ironsight.wpplugin.macromachine.Layers.CityBuilder.CityLayerEditor;
import org.ironsight.wpplugin.macromachine.Layers.HeatMapLayer;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.PathTool;
import org.ironsight.wpplugin.macromachine.Layers.HeightBrush.HeightBrush;
import org.ironsight.wpplugin.macromachine.Layers.WaterBrush.WaterBrush;
import org.ironsight.wpplugin.macromachine.operations.MacroDialogOperation;
import org.ironsight.wpplugin.macromachine.operations.PreviewOperation;
import org.ironsight.wpplugin.macromachine.threeDRendering.PreviewWarmUp;
import org.pepsoft.worldpainter.Platform;
import org.pepsoft.worldpainter.WPContext;
import org.pepsoft.worldpainter.WorldPainterView;
import org.pepsoft.worldpainter.layers.CustomLayer;
import org.pepsoft.worldpainter.layers.Layer;
import org.pepsoft.worldpainter.layers.LayerEditor;
import org.ironsight.wpplugin.macromachine.i18n.Fonts;
import org.pepsoft.worldpainter.operations.Operation;
import org.pepsoft.worldpainter.plugins.*;

/**
 * The main plugin class. This demo combines the various providers in one plugin
 * class. You could of course also separate them out into separate plugins
 * classes for clarity. And of course you can leave out any providers for
 * services your plugin does not provide.
 *
 * <p>
 * <strong>Note:</strong> this class is referred to from the {@code
 * org.pepsoft.worldpainter.plugins} file, so when you rename or copy it, be
 * sure to keep that file up-to-date.
 */
@SuppressWarnings("unused") // Instantiated by WorldPainter
public class MacroMachinePlugin extends AbstractPlugin
        implements
            // This demo has the plugin class implementing all of these, but they may also
            // be implemented by separate
            // classes, as long as each class implements Plugin and is mentioned in the
            // org.pepsoft.worldpainter.plugins
            // registry file
            LayerProvider, // Implement this to provide one or more singular, unconfigurable layers
            OperationProvider, // Implement this to provide one or more custom operations for the Tools
            // panel
            CustomLayerProvider,
            LayerEditorProvider
{

    public WorldPainterView view;

    @Override
    public void init(WPContext context) {
        super.init(context);
        PreviewWarmUp.startInBackground();
    }

    public static MacroMachinePlugin getInstance() {
        if (instance == null)
            instance = new MacroMachinePlugin();
        return instance;
    }

    private static MacroMachinePlugin instance;

    /** Short, human-readble name of the plugin. */
    public static final String NAME = "Macro Machine";

    // LayerProvider
    private List<Layer> LAYERS;

    // OperationProvider
    private List<Operation> OPERATIONS;

    public static void error(String mssg) {
        if (logger != null)
            logger.error("MacroMachine:" + mssg);
        else
            System.err.println(mssg);
    }

    private static org.slf4j.Logger logger;

    /** The plugin class must have a default (public, no arguments) constructor. */
    public MacroMachinePlugin() {
        super(NAME, VERSION);
        instance = this;
        logger = org.slf4j.LoggerFactory.getLogger(WPPluginManager.class);
    }

    @Override
    public List<Layer> getLayers() {
        if (LAYERS == null) {
            LAYERS = new ArrayList<>();
            LAYERS.add(MacroSelectionLayer.INSTANCE);
            LAYERS.add(HeatMapLayer.INSTANCE);
            LAYERS.add(PreviewOperation.annotationLayer);
        }
        return LAYERS;
    }

    @Override
    public List<Operation> getOperations() {
        if (OPERATIONS == null) {
            Fonts.install(); // before WorldPainter shows the tools' tooltips
            OPERATIONS = new ArrayList<>();
            OPERATIONS.add(new MacroDialogOperation());
            OPERATIONS.add(new PreviewOperation());
            OPERATIONS.add(new CityEditToolOperation());
            OPERATIONS.add(new PathTool());
            OPERATIONS.add(new WaterBrush());
            OPERATIONS.add(new HeightBrush());
        }
        return OPERATIONS;
    }

    @Override
    public List<Class<? extends CustomLayer>> getCustomLayers() {
        List<Class<? extends CustomLayer>> customLayerTypes = new ArrayList<>();
        customLayerTypes.add(CityLayer.class);
        return customLayerTypes;
    }

    @Override
    public <L extends Layer> LayerEditor<L> createLayerEditor(Platform platform, Class<L> layerType) {
        if (layerType == CityLayer.class) {
            return (LayerEditor<L>) new CityLayerEditor();
        }
        return null;
    }
}
