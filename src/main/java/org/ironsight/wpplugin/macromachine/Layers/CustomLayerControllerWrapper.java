package org.ironsight.wpplugin.macromachine.Layers;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import org.ironsight.wpplugin.macromachine.operations.ValueProviders.LayerProvider;
import org.pepsoft.worldpainter.CustomLayerController;
import org.pepsoft.worldpainter.layers.CustomLayer;
import org.pepsoft.worldpainter.layers.Layer;

/**
 * API to worldpainters CustomLayerController, that manages all custom layers
 * use to get proper list of customlayers avaialble in WP use to register new
 * custom layers to WP
 */
public class CustomLayerControllerWrapper implements LayerProvider
{
    private CustomLayerController controller;

    public CustomLayerControllerWrapper() {
    }

    private CustomLayerController getController() {
        if (controller == null)
            this.controller = getCustomLayerController();
        return controller;
    }

    public List<CustomLayer> getCustomLayers() {
        try {
            Class<?> controllerClass = Class.forName("org.pepsoft.worldpainter.CustomLayerController");
            Method m = controllerClass.getDeclaredMethod("getCustomLayers");
            m.setAccessible(true);
            List<CustomLayer> layers = (List<CustomLayer>) m.invoke(getController());
            return layers;
        } catch (ReflectiveOperationException | NullPointerException e) {
            return List.of();
        } catch (Exception ex) {
            return List.of();
        }
    }

    private CustomLayerController getCustomLayerController() {
        // private final CustomLayerController customLayerController
        // in org.pepsoft.worldpainter.App.java
        try {
            Class<?> appClass = Class.forName("org.pepsoft.worldpainter.App");
            java.lang.reflect.Method method = appClass.getMethod("getInstanceIfExists");
            Object appInstance = method.invoke(null);
            if (appInstance == null)
                return null;
            Field customLayerControllerField = appInstance.getClass().getDeclaredField("customLayerController");
            customLayerControllerField.setAccessible(true);
            return (CustomLayerController) customLayerControllerField.get(appInstance);
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public Layer getLayerById(String layerId, Consumer<String> layerNotFoundError) {
        HashMap<String, CustomLayer> layers = new HashMap<>();
        getCustomLayers().forEach(l -> layers.put(l.getId(), l));
        if (layers.containsKey(layerId))
            return layers.get(layerId);
        layerNotFoundError.accept(layerId);
        return null;
    }

    @Override
    public List<Layer> getLayers() {
        return new ArrayList<>(getCustomLayers());
    }

    @Override
    public void addLayer(Layer layer) {
        if (!(layer instanceof CustomLayer customLayer))
            return;

        CustomLayerController layerController = getController();
        if (layerController == null) {
            System.err.println(
                    "Failed to register custom layer " + customLayer.getId() + ": WorldPainter is not running");
            return;
        }
        // registration builds palette frames, so it runs on the EDT; macros call this
        // from a worker thread
        SwingUtilities.invokeLater(() -> register(layerController, customLayer));
    }

    /**
     * Registers the layer unless an earlier queued call already did. Must run on
     * the EDT.
     */
    private static void register(CustomLayerController layerController, CustomLayer customLayer) {
        try {
            Method getLayers = CustomLayerController.class.getDeclaredMethod("getCustomLayers");
            getLayers.setAccessible(true);
            List<?> registered = (List<?>) getLayers.invoke(layerController);
            if (registered.stream().anyMatch(l -> ((CustomLayer) l).getId().equals(customLayer.getId())))
                return;
            // package-private in WorldPainter: void registerCustomLayer(CustomLayer layer,
            // boolean activate)
            Method registerMethod = CustomLayerController.class.getDeclaredMethod("registerCustomLayer",
                    CustomLayer.class, boolean.class);
            registerMethod.setAccessible(true);
            registerMethod.invoke(layerController, customLayer, true);
        } catch (ReflectiveOperationException e) {
            System.err.println("Failed to register custom layer " + customLayer.getId() + ": " + e);
        }
    }

    @Override
    public boolean existsLayerWithId(String layerId) {
        HashMap<String, CustomLayer> layers = new HashMap<>();
        getCustomLayers().forEach(l -> layers.put(l.getId(), l));
        return (layers.containsKey(layerId));
    }
}
