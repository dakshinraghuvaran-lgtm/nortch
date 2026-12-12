import { createContext, useContext, useEffect } from "react";

/*
 * Shared by the widgets on the desktop layer (Widgets.jsx):
 *   WidgetCtx   lets a widget change its own options or remove itself
 *   extraHits   elements outside the widgets' boxes that take clicks (menus,
 *               panels, the Desktop music player), added to the window's hit area
 */

export const WidgetCtx = createContext({
  /** Merge `patch` into the widget's options and save. */
  update: () => {},
  remove: () => {},
  /** True in the Settings gallery: no menus, nothing that opens over the screen. */
  preview: true,
});

export const useWidgetCtx = () => useContext(WidgetCtx);

export const extraHits = new Set();

/** While `on`, the element in `ref` takes clicks even outside any widget's box. */
export function useExtraHit(ref, on = true) {
  useEffect(() => {
    const el = ref.current;
    if (!on || !el) return;
    extraHits.add(el);
    return () => extraHits.delete(el);
  }, [ref, on]);
}
