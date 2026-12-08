package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.client.ui.UiReadingContent;
import design.inherent.reform.presentation.FormGeometry;
import design.inherent.reform.presentation.FormTokens;
import design.inherent.reform.presentation.SectionNavigation;
import design.inherent.reform.presentation.ThemeValues;
import design.inherent.reform.presentation.UiGrid;
import design.inherent.reform.presentation.UiLayout;
import design.inherent.reform.presentation.ui.UiDisclosure;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** Measured configuration rows; native widgets retain their own keyboard and narration behavior. */
final class FormPanel extends ScrollFrame {
  private static final int VIEWPORT_BORDER = 6, SCROLLBAR_GUTTER = 8;
  static final int ACTIVE_TEXT = FormTokens.Color.TEXT_ACTIVE;
  static final int TITLE_TEXT = FormTokens.Color.TEXT;
  static final int ERROR_TEXT = FormTokens.Color.TEXT_ERROR;
  static final int DESCRIPTION_TEXT = FormTokens.Color.TEXT_SUPPORTING;

  static NavigationButton navigationButton(
      Component label, int width, boolean category, boolean selected, Runnable action) {
    return new NavigationButton(label, width, category, selected, action);
  }

  static NavigationButton subsectionButton(Component label, int width, Runnable action) {
    var button = new NavigationButton(label, width, false, false, action);
    button.indent = 24;
    return button;
  }

  static NavigationButton sectionButton(Component label, int width, Runnable action) {
    var button = new NavigationButton(label, width, true, false, action);
    button.indent = 18;
    return button;
  }

  static final class NavigationButton extends NativeNavigationButton {
    private final boolean category;
    private boolean selected;
    private int indent;
    private int markerWidth;
    private Boolean expanded;
    private Component context = Component.empty();
    private ClientTheme theme = ClientTheme.standard();

    void theme(ClientTheme theme) {
      this.theme = theme;
      setMessage(
          theme.text(
              category ? ClientTheme.TextRole.HEADING : ClientTheme.TextRole.LABEL, getMessage()));
    }

    NavigationButton(
        Component label, int width, boolean category, boolean selected, Runnable action) {
      super(label, width, action);
      this.category = category;
      this.selected = selected;
      indent = category ? 4 : 12;
    }

    int labelWidth() {
      return Math.max(1, getWidth() - indent - markerWidth - 4);
    }

    void treeRow(int leading, Boolean expanded) {
      indent = 4 + leading;
      markerWidth = 12;
      this.expanded = expanded;
    }

    void selected(boolean value) {
      selected = value;
    }

    void context(Component value) {
      context = value.copy();
    }

    @Override
    protected void renderNavigation(FormCanvas graphics, int mx, int my, float tick) {
      if (selected) {
        graphics.fill(
            getX(),
            getY(),
            getX() + width,
            getY() + height,
            theme.values().value(ThemeValues.Role.LINE_SELECTED));
        graphics.fill(
            getX() + 1,
            getY() + 1,
            getX() + width - 1,
            getY() + height - 1,
            theme.values().value(ThemeValues.Role.SURFACE_SELECTED));
      } else if (isHoveredOrFocused())
        graphics.fill(
            getX(),
            getY(),
            getX() + width,
            getY() + height,
            theme.values().value(ThemeValues.Role.SURFACE_HOVER));
      renderString(
          graphics,
          Minecraft.getInstance().font,
          theme.color(
              selected
                  ? ClientTheme.TextRole.ACTIVE
                  : category ? ClientTheme.TextRole.HEADING : ClientTheme.TextRole.LABEL));
      if (isFocused()) {
        int edge = theme.values().value(ThemeValues.Role.FOCUS);
        graphics.fill(getX(), getY(), getX() + width, getY() + 2, edge);
        graphics.fill(getX(), getY() + height - 2, getX() + width, getY() + height, edge);
        graphics.fill(getX(), getY(), getX() + 2, getY() + height, edge);
        graphics.fill(getX() + width - 2, getY(), getX() + width, getY() + height, edge);
      }
    }

    public void renderString(FormCanvas graphics, net.minecraft.client.gui.Font font, int color) {
      var lines = font.split(getMessage(), labelWidth());
      int y = getY() + (getHeight() - lines.size() * font.lineHeight) / 2;
      if (expanded != null)
        graphics.drawArgb(
            font,
            Component.literal(expanded ? "−" : "+").getVisualOrderText(),
            getX() + indent,
            y,
            color,
            true);
      for (var line : lines) {
        graphics.drawArgb(font, line, getX() + indent + markerWidth, y, color, true);
        y += font.lineHeight;
      }
    }

    @Override
    public void updateWidgetNarration(NarrationElementOutput output) {
      super.updateWidgetNarration(output);
      if (!context.getString().isEmpty()) output.add(NarratedElementType.HINT, context);
      var position = Component.empty();
      if (expanded != null)
        position.append(
            expanded
                ? Component.translatableWithFallback("reform.settings.section_expanded", "Expanded")
                : Component.translatableWithFallback(
                    "reform.settings.section_collapsed", "Collapsed"));
      if (selected) {
        if (!position.getString().isEmpty()) position.append(", ");
        position.append(
            Component.translatableWithFallback(
                "reform.settings.selected_section", "Selected section"));
      }
      if (!position.getString().isEmpty()) output.add(NarratedElementType.POSITION, position);
    }
  }

  private final java.util.Map<AbstractWidget, ClientTheme> controlThemes =
      new java.util.IdentityHashMap<>();

  private record Row(
      String key,
      Component label,
      Component summary,
      List<AbstractWidget> controls,
      boolean heading,
      String anchor,
      boolean field,
      int boundary,
      String relationship,
      List<FormGeometry.Size> preferred,
      ClientTheme theme,
      ClientTheme.TextRole labelRole,
      UiDisclosure disclosure,
      UiDisclosure summaryDisclosure) {}

  private final java.util.Map<String, UiDisclosure> disclosures = new java.util.HashMap<>();
  private final java.util.Map<String, UiDisclosure> summaryDisclosures = new java.util.HashMap<>();

  void summaryDisclosure(String key, UiDisclosure admission) {
    summaryDisclosures.put(key, admission);
  }

  private final java.util.Map<AbstractWidget, UiDisclosure> widgetDisclosures =
      new java.util.IdentityHashMap<>();
  private int disclosureLimit;

  void disclosure(String key, UiDisclosure captured, int maximumChecks) {
    disclosures.put(key, captured);
    disclosureLimit = Math.max(disclosureLimit, maximumChecks);
  }

  private UiDisclosure disclosureFor(String key) {
    if (key == null) return UiDisclosure.OPEN;
    var exact = disclosures.get(key);
    if (exact != null) return exact;
    String longest = null;
    for (var parent : disclosures.keySet())
      if ((key.startsWith(parent + "/") || key.startsWith(parent + ":"))
          && (longest == null || parent.length() > longest.length())) longest = parent;
    return longest == null ? UiDisclosure.OPEN : disclosures.get(longest);
  }

  private boolean allowed(AbstractWidget widget) {
    if (!widgetDisclosures.getOrDefault(widget, UiDisclosure.OPEN).allowed()) return false;
    var clip = widgetClips.get(widget);
    return clip == null || clip.disclosure().allowed() && clip.bounds().isPresent();
  }

  private Row row(
      String key,
      Component label,
      Component summary,
      List<AbstractWidget> controls,
      boolean heading,
      String anchor,
      boolean field,
      int boundary,
      String relationship) {
    return row(
        key,
        label,
        summary,
        controls,
        heading,
        anchor,
        field,
        boundary,
        relationship,
        heading ? ClientTheme.TextRole.HEADING : ClientTheme.TextRole.LABEL);
  }

  private Row row(
      String key,
      Component label,
      Component summary,
      List<AbstractWidget> controls,
      boolean heading,
      String anchor,
      boolean field,
      int boundary,
      String relationship,
      ClientTheme.TextRole labelRole) {
    var admission = disclosureFor(key);
    var summaryGuards = new ArrayList<UiDisclosure>();
    summaryGuards.add(admission);
    summaryGuards.add(summaryDisclosures.getOrDefault(key, UiDisclosure.OPEN));
    var artwork = entryArtwork.get(key);
    if (field && artwork != null && !artwork.eyebrow().getString().isEmpty())
      label =
          Component.empty()
              .append(
                  currentTheme
                      .text(ClientTheme.TextRole.SUPPORT, artwork.eyebrow())
                      .copy()
                      .withStyle(
                          style ->
                              style.withColor(currentTheme.color(ClientTheme.TextRole.SUPPORT))))
              .append("\n")
              .append(label);
    for (var control : controls) {
      var own =
          controlIds.containsKey(control) ? disclosureFor(controlIds.get(control)) : admission;
      widgetDisclosures.put(control, own);
      summaryGuards.add(own);
      var controlTheme = controlThemes.getOrDefault(control, currentTheme);
      if (control instanceof NativeGraphicWidget graphic) graphic.theme(controlTheme);
      else ClientControls.theme(control, controlTheme);
      ControlSizing.protect(control);
      if (control instanceof NavigationButton navigationButton)
        navigationButton.theme(controlTheme);
      else if (control instanceof InformationButton information) information.theme(controlTheme);
    }
    return new Row(
        key,
        currentTheme.text(labelRole, label),
        currentTheme.text(ClientTheme.TextRole.SUPPORT, summary),
        controls,
        heading,
        anchor,
        field,
        boundary,
        relationship,
        controls.stream().map(ControlSizing::preferred).toList(),
        currentTheme,
        labelRole,
        admission,
        UiDisclosure.all(summaryGuards, disclosureLimit));
  }

  private record Positioned(
      AbstractWidget widget, int x, int y, String key, int width, int height) {}

  record Inspection(
      List<ClientUiInspectionSnapshot.Control> controls,
      List<UiDisclosure> admissions,
      int unobservedControls,
      boolean truncated) {}

  /**
   * Only owned committed layout and native parent fields; never asks a widget to describe itself.
   */
  Inspection inspectControls(java.util.Map<String, Long> scopes, int maximum) {
    var result = new ArrayList<ClientUiInspectionSnapshot.Control>();
    var admissions = new ArrayList<UiDisclosure>();
    int visited = 0, unobserved = 0;
    boolean truncated = false;
    for (var at : positions) {
      if (visited++ == maximum) {
        truncated = true;
        break;
      }
      var scope = scopes.get(at.key());
      if (scope == null) {
        unobserved++;
        continue;
      }
      var admission = widgetDisclosures.getOrDefault(at.widget(), UiDisclosure.OPEN);
      if (!admission.allowed()) {
        unobserved++;
        continue;
      }
      var clip = widgetClips.get(at.widget());
      if (clip != null && !clip.disclosure().allowed()) {
        unobserved++;
        continue;
      }
      admissions.add(admission);
      if (clip != null) admissions.add(clip.disclosure());
      var bounds =
          new FormGeometry.Placement(
              left + border + at.x(),
              top + border + at.y() - (int) scrollDistance,
              at.width(),
              at.height());
      var effective =
          FormGeometry.intersection(bounds, new FormGeometry.Placement(left, top, width, height));
      if (clip != null)
        effective =
            clip.bounds()
                .flatMap(value -> FormGeometry.intersection(bounds, screenClip(value)))
                .flatMap(
                    value ->
                        FormGeometry.intersection(
                            value, new FormGeometry.Placement(left, top, width, height)));
      boolean focused = getFocused() == at.widget();
      result.add(
          new ClientUiInspectionSnapshot.Control(
              scope,
              result.size(),
              bounds,
              effective,
              at.widget().visible,
              at.widget().active,
              focused,
              focused && isDragging()));
    }
    return new Inspection(List.copyOf(result), List.copyOf(admissions), unobserved, truncated);
  }

  private record Layout(
      Row row,
      int x,
      int y,
      int height,
      int width,
      int textWidth,
      int textY,
      int summaryY,
      boolean stacked,
      int metadataY,
      Component metadata) {
    Layout(
        Row row,
        int x,
        int y,
        int height,
        int width,
        int textWidth,
        int textY,
        int summaryY,
        boolean stacked) {
      this(row, x, y, height, width, textWidth, textY, summaryY, stacked, 0, Component.empty());
    }
  }

  private final java.util.Map<String, ClientEntryMetadata> entryMetadata =
      new java.util.HashMap<>();

  void entryMetadata(String key, ClientEntryMetadata value) {
    entryMetadata.put(key, java.util.Objects.requireNonNull(value));
    entryFacts(key, ClientEntryFacts.fromMetadata(value));
  }

  private final java.util.Map<String, ClientEntryFacts> entryFacts = new java.util.HashMap<>();
  private final java.util.Map<String, List<EntryFactWidget>> entryFactWidgets =
      new java.util.HashMap<>();
  private ClientEntryFacts.Mode entryFactsMode = ClientEntryFacts.Mode.QUIET_LABELS;

  void entryFactsMode(ClientEntryFacts.Mode mode) {
    entryFactsMode = java.util.Objects.requireNonNull(mode);
  }

  void entryFacts(String key, ClientEntryFacts value) {
    entryFacts.put(key, java.util.Objects.requireNonNull(value));
    int count = value.facts().size() + (value.status().isPresent() ? 1 : 0);
    var widgets = entryFactWidgets.computeIfAbsent(key, ignored -> new ArrayList<>());
    while (widgets.size() > count) widgets.removeLast();
    while (widgets.size() < count) widgets.add(new EntryFactWidget());
  }

  private Component entryFactsCaption(String key) {
    var value = entryFacts.get(key);
    var caption = Component.empty();
    if (value == null) return caption;
    for (var fact : value.facts()) {
      if (!caption.getString().isEmpty()) caption.append(" · ");
      caption.append(fact.caption(entryFactsMode));
    }
    value
        .status()
        .ifPresent(
            status -> {
              if (!caption.getString().isEmpty()) caption.append("\n");
              caption.append(status.text());
            });
    return caption;
  }

  private int measureEntryFacts(Row row, int left, int y, int wrap) {
    var value = entryFacts.get(row.key);
    if (value == null || !row.summaryDisclosure.allowed()) return 0;
    var widgets = entryFactWidgets.get(row.key);
    int x = 0, lineY = 0, lineHeight = 0;
    int gap = row.theme.values().value(ThemeValues.Role.SPACE_INLINE);
    int lineGap = row.theme.values().value(ThemeValues.Role.SPACE_TEXT);
    for (int index = 0; index < value.facts().size(); index++) {
      var widget = widgets.get(index);
      widget.fact(row.label, value.facts().get(index), entryFactsMode, row.theme);
      int width = Math.min(wrap, widget.preferredWidth());
      if (x > 0 && x + width > wrap) {
        lineY += lineHeight + lineGap;
        x = 0;
        lineHeight = 0;
      }
      widget.measure(width);
      widgetDisclosures.put(widget, row.summaryDisclosure);
      positions.add(
          new Positioned(
              widget,
              left + x,
              y + lineY,
              row.key + "/facts/" + index,
              widget.getWidth(),
              widget.getHeight()));
      x += width + gap;
      lineHeight = Math.max(lineHeight, widget.getHeight());
    }
    int height = lineY + lineHeight;
    if (value.status().isPresent()) {
      if (height > 0) height += lineGap;
      var widget = widgets.getLast();
      widget.status(row.label, value.status().orElseThrow(), row.theme);
      widget.measure(wrap);
      widgetDisclosures.put(widget, row.summaryDisclosure);
      positions.add(
          new Positioned(
              widget,
              left,
              y + height,
              row.key + "/facts/status",
              widget.getWidth(),
              widget.getHeight()));
      height += widget.getHeight();
    }
    return height;
  }

  record EntryArtwork(
      Component eyebrow,
      java.util.Optional<FormGeometry.Size> leadingOffer,
      ClientEntryGraphic leading,
      ClientEntryGraphic background) {}

  private record ArtworkLayout(
      Row row,
      EntryArtwork content,
      int x,
      int y,
      int width,
      int height,
      int leadingWidth,
      int leadingHeight) {}

  private final java.util.Map<String, EntryArtwork> entryArtwork = new java.util.HashMap<>();
  private final java.util.Map<Row, ArtworkLayout> artworkLayout = new java.util.IdentityHashMap<>();

  void entryArtwork(String key, EntryArtwork content) {
    entryArtwork.put(key, content);
  }

  private record Outline(
      int left, int width, int top, int bottom, int labelWidth, ClientTheme theme) {}

  private record Frame(int left, int width, int top, int labelWidth, ClientTheme theme) {}

  private record GridGeometry(UiGrid.Grid grid, List<UiGrid.Cell> cells) {}

  private enum Cell {
    INSTANCE
  }

  private record BackgroundSpec(ThemeValues.Role color) {}

  private record ClipSpec(UiLayout.Insets insets) {}

  private enum PopupAnchorSpec {
    INSTANCE
  }

  private record ClipLayout(
      Row marker,
      FormGeometry.Placement bounds,
      UiLayout.Insets insets,
      MeasuredSlice from,
      MeasuredSlice to,
      int firstRow,
      int lastRow) {}

  private record PopupAnchorLayout(
      Row marker,
      FormGeometry.Placement bounds,
      int firstRow,
      int lastRow,
      UiDisclosure admission) {}

  private final List<PopupAnchorLayout> popupAnchors = new ArrayList<>();

  void beginPopupAnchor(String id) {
    beginMeasured(id, PopupAnchorSpec.INSTANCE);
  }

  /**
   * Current committed geometry and clip only; no source reads, effects, or widget introspection.
   */
  java.util.Optional<PopupAnchor.Geometry> anchorGeometry(String id) {
    for (var at : popupAnchors) {
      if (!id.equals(at.marker().key()) || !at.admission().allowed()) continue;
      var border = screenClip(at.bounds());
      var visible =
          FormGeometry.intersection(border, new FormGeometry.Placement(left, top, width, height));
      var admissions = new ArrayList<UiDisclosure>();
      admissions.add(at.admission());
      for (var clip : clips) {
        if (clip.firstRow() < at.firstRow() && clip.lastRow() > at.lastRow()) {
          admissions.add(clip.marker().disclosure());
          if (!clip.marker().disclosure().allowed()) return java.util.Optional.empty();
          var cropped = FormGeometry.insetClip(clip.bounds(), clip.insets());
          visible =
              visible.flatMap(
                  v -> cropped.flatMap(c -> FormGeometry.intersection(v, screenClip(c))));
        }
      }
      if (visible.isEmpty()) return java.util.Optional.empty();
      return java.util.Optional.of(
          new PopupAnchor.Geometry(
              new design.inherent.reform.presentation.PopupLayout.Anchor(border, visible),
              UiDisclosure.all(admissions, disclosureLimit)));
    }
    return java.util.Optional.empty();
  }

  private record ClipState(
      java.util.Optional<FormGeometry.Placement> bounds, UiDisclosure disclosure) {}

  private final List<ClipLayout> clips = new ArrayList<>();
  private final java.util.Map<Object, ClipState> paintClips = new java.util.IdentityHashMap<>();
  private final java.util.Map<AbstractWidget, ClipState> widgetClips =
      new java.util.IdentityHashMap<>();
  private final java.util.Map<AbstractWidget, String> nativeTargets =
      new java.util.IdentityHashMap<>();

  void beginClip(String id, UiLayout.Insets insets) {
    beginMeasured(id, new ClipSpec(java.util.Objects.requireNonNull(insets)));
  }

  private void applyClip(List<?> entries, int from, int to, ClipState clip) {
    for (int i = from; i < to; i++) {
      if (--remainingMeasurements < 0)
        throw new IllegalStateException("Measured layout exceeds 65536 row visits");
      var key = entries.get(i);
      var prior = paintClips.get(key);
      paintClips.put(
          key,
          prior == null
              ? clip
              : new ClipState(
                  prior
                      .bounds()
                      .flatMap(a -> clip.bounds().flatMap(b -> FormGeometry.intersection(a, b))),
                  UiDisclosure.all(
                      List.of(prior.disclosure(), clip.disclosure()), disclosureLimit)));
    }
  }

  private void measureClips() {
    paintClips.clear();
    widgetClips.clear();
    nativeTargets.clear();
    if (clips.isEmpty()) return;
    for (var clip : clips) {
      var state =
          new ClipState(
              FormGeometry.insetClip(clip.bounds(), clip.insets()), clip.marker().disclosure());
      applyClip(positions, clip.from().positions(), clip.to().positions(), state);
      applyClip(layout, clip.from().layouts(), clip.to().layouts(), state);
      applyClip(outlines, clip.from().outlines(), clip.to().outlines(), state);
      applyClip(backgrounds, clip.from().backgrounds(), clip.to().backgrounds(), state);
    }
    for (var at : positions) {
      var clip = paintClips.get(at);
      if (clip != null)
        widgetClips.put(
            at.widget(),
            new ClipState(
                clip.bounds()
                    .flatMap(
                        b ->
                            FormGeometry.intersection(
                                b,
                                new FormGeometry.Placement(
                                    at.x(),
                                    at.y(),
                                    at.widget().getWidth(),
                                    at.widget().getHeight()))),
                clip.disclosure()));
    }
    for (var at : layout) {
      for (var widget : at.row().controls())
        nativeTargets.put(widget, controlIds.getOrDefault(widget, at.row().key()));
      var clip = paintClips.get(at);
      if (clip != null)
        paintClips.put(
            at,
            new ClipState(
                clip.bounds()
                    .flatMap(
                        b ->
                            FormGeometry.intersection(
                                b,
                                new FormGeometry.Placement(
                                    at.x(), at.y(), at.width(), at.height()))),
                clip.disclosure()));
    }
  }

  /** Geometry currentness for this native attachment, not authority for a service command. */
  boolean nativeCallbackAllowed(String id) {
    if (widgetClips.isEmpty()) return true;
    boolean clippedTarget = false;
    for (var at : positions) {
      if (!id.equals(nativeTargets.get(at.widget()))) continue;
      var clip = widgetClips.get(at.widget());
      if (clip == null) return true;
      clippedTarget = true;
      if (allowed(at.widget())) return true;
    }
    return !clippedTarget;
  }

  @Override
  protected boolean hasPointerBounds() {
    return !widgetClips.isEmpty();
  }

  private boolean pointerAllowed(AbstractWidget widget, double x, double y) {
    var clip = widgetClips.get(widget);
    return clip == null
        || clip.disclosure().allowed()
            && clip.bounds().isPresent()
            && x >= left
            && x < right - SCROLLBAR_GUTTER
            && y >= top
            && y < bottom
            && clip.bounds()
                .orElseThrow()
                .contains(x - left - border, y - top - border + (int) scrollDistance);
  }

  @Override
  protected List<? extends GuiEventListener> pointerTargets(double x, double y) {
    return children().stream()
        .filter(child -> !(child instanceof AbstractWidget widget) || pointerAllowed(widget, x, y))
        .toList();
  }

  private record BackgroundLayout(Row marker, int x, int y, int width, int height, int argb) {}

  private final List<BackgroundLayout> backgrounds = new ArrayList<>();

  private record MeasuredWidth(int x, int width) {}

  private final List<MeasuredWidth> measuredWidths = new ArrayList<>();

  // Parent proposals are not child border boxes. Completed containers replace their descendant
  // widths, so an outer modifier sees its immediate child's frame rather than overflowing leaves.
  private MeasuredWidth measuredWidth(int from, int fallbackLeft) {
    int left = Integer.MAX_VALUE, right = Integer.MIN_VALUE;
    for (int i = from; i < measuredWidths.size(); i++) {
      if (--remainingMeasurements < 0)
        throw new IllegalStateException("Measured layout exceeds 65536 row visits");
      var at = measuredWidths.get(i);
      left = Math.min(left, at.x());
      right = Math.max(right, Math.addExact(at.x(), at.width()));
    }
    return left == Integer.MAX_VALUE
        ? new MeasuredWidth(fallbackLeft, 1)
        : new MeasuredWidth(left, Math.subtractExact(right, left));
  }

  void beginBackground(String id, ThemeValues.Role color) {
    if (!java.util.Objects.requireNonNull(color).color())
      throw new IllegalArgumentException("A background needs a color role");
    beginMeasured(id, new BackgroundSpec(color));
  }

  private final java.util.Map<Row, UiLayout.Offer> viewportOffers =
      new java.util.IdentityHashMap<>();
  private final java.util.Map<Row, Integer> viewportHeights = new java.util.IdentityHashMap<>();

  void viewportHeight(AbstractWidget widget, UiLayout.Offer offer) {
    if (widget instanceof NativeGraphicWidget graphic) graphic.flexibleRaster();
    var row = rows.getLast();
    if (row.controls.size() != 1 || row.controls.getFirst() != widget)
      throw new IllegalArgumentException("A viewport offer needs one owned native leaf");
    int minimum = widget instanceof ChoiceListWidget list ? list.minimumViewportHeight() : 20;
    int maximum =
        widget instanceof ChoiceListWidget list ? list.maximumViewportHeight() : UiLayout.LIMIT;
    int low = Math.min(maximum, Math.max(minimum, offer.minimum()));
    int high = Math.max(low, Math.min(maximum, offer.maximum()));
    viewportOffers.put(
        row,
        new UiLayout.Offer(
            low, Math.clamp(offer.preferred(), low, high), high, offer.grow(), offer.shrink()));
  }

  private final java.util.Map<Row, Object> measuredGroups = new java.util.IdentityHashMap<>();
  private final java.util.Map<Integer, Integer> measuredEnds = new java.util.HashMap<>();

  void beginMeasured(String id, Object spec) {
    if (!(spec instanceof UiLayout.Row
        || spec instanceof UiLayout.Browser
        || spec instanceof UiLayout.FrameSpec
        || spec instanceof UiLayout.Insets
        || spec instanceof BackgroundSpec
        || spec instanceof ClipSpec
        || spec == PopupAnchorSpec.INSTANCE
        || spec instanceof GridGeometry
        || spec == Cell.INSTANCE))
      throw new IllegalArgumentException("Use a declared measured container");
    var marker =
        row(id, Component.empty(), Component.empty(), List.of(), false, null, false, 2, null);
    measuredGroups.put(marker, spec);
    rows.add(marker);
  }

  void beginGrid(String id, UiGrid.Grid grid, List<UiGrid.Cell> cells) {
    UiGrid.validate(grid, cells);
    beginMeasured(id, new GridGeometry(grid, List.copyOf(cells)));
  }

  void beginCell(String id) {
    beginMeasured(id, Cell.INSTANCE);
  }

  void endMeasured() {
    rows.add(
        row(null, Component.empty(), Component.empty(), List.of(), false, null, false, -2, null));
  }

  private final List<Outline> outlines = new ArrayList<>();

  private record LayoutProblem(Row marker, Row notice, java.util.Set<String> hidden) {}

  private final List<LayoutProblem> layoutProblems = new ArrayList<>();

  UiReadingContent layoutReading(UiReadingContent content, String nativePrefix) {
    if (layoutProblems.isEmpty() && clips.isEmpty()) return content;
    var hidden = new java.util.HashSet<String>();
    for (var at : positions) {
      if (!widgetClips.containsKey(at.widget()) || allowed(at.widget())) continue;
      var id = nativeTargets.get(at.widget());
      if (id != null) hidden.add(id);
    }
    for (var at : layout) {
      var clip = paintClips.get(at);
      if (clip != null && (clip.bounds().isEmpty() || !clip.disclosure().allowed())) {
        if (at.row().key() != null) hidden.add(at.row().key());
        for (var widget : at.row().controls()) {
          var id = controlIds.get(widget);
          if (id != null) hidden.add(id);
        }
      }
    }
    var entries = new ArrayList<UiReadingContent.Entry>();
    var order = new java.util.HashMap<String, Integer>();
    for (int i = 0; i < rows.size(); i++)
      if (rows.get(i).key != null) order.putIfAbsent(rows.get(i).key, i);
    for (var problem : layoutProblems) {
      if (problem.marker().key == null || !problem.marker().key.startsWith(nativePrefix)) continue;
      hidden.addAll(problem.hidden());
      if (!problem.marker().disclosure.allowed()) continue;
      var notice = problem.notice();
      order.put(notice.key, order.getOrDefault(problem.marker().key, -1));
      entries.add(
          new UiReadingContent.Entry(
              notice.key,
              UiReadingContent.Role.ALERT,
              notice.label.getString(),
              notice.summary.getString(),
              false));
    }
    for (var entry : content.entries()) if (!hidden.contains(entry.id())) entries.add(entry);
    entries.sort(java.util.Comparator.comparingInt(entry -> order.getOrDefault(entry.id(), -1)));
    return new UiReadingContent(entries);
  }

  private String rememberedFocus;
  private boolean restorePending;

  void beginGroup(String id, Component label) {
    rows.add(row(id, label, Component.empty(), List.of(), true, id, false, 1, null));
  }

  void endGroup() {
    rows.add(
        row(null, Component.empty(), Component.empty(), List.of(), true, null, false, -1, null));
  }

  private final List<Row> rows = new ArrayList<>();
  private final java.util.Set<AbstractWidget> joinedControls =
      java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
  private final List<Positioned> positions = new ArrayList<>();
  private final List<Layout> layout = new ArrayList<>();
  private final Minecraft client;
  private final boolean navigation;
  private final ClientTheme baseTheme;
  private ClientTheme currentTheme;
  private int extent;
  private boolean finished;
  private String highlighted;
  private SectionNavigation sections = new SectionNavigation();

  FormPanel(Minecraft client, int x, int y, int width, int height, boolean navigation) {
    this(client, x, y, width, height, navigation, ClientTheme.standard());
  }

  FormPanel(
      Minecraft client,
      int x,
      int y,
      int width,
      int height,
      boolean navigation,
      ClientTheme theme) {
    super(width, height, y, x, VIEWPORT_BORDER);
    baseTheme = currentTheme = java.util.Objects.requireNonNull(theme);
    this.client = client;
    this.navigation = navigation;
  }

  ClientTheme theme() {
    return currentTheme;
  }

  void scoped(ClientTheme theme, Runnable append) {
    var before = currentTheme;
    currentTheme = java.util.Objects.requireNonNull(theme);
    try {
      append.run();
    } finally {
      currentTheme = before;
    }
  }

  void heading(Component label) {
    rows.add(
        row(
            null,
            label.copy().withStyle(net.minecraft.ChatFormatting.BOLD),
            Component.empty(),
            List.of(),
            true,
            null,
            false,
            0,
            null,
            ClientTheme.TextRole.TITLE));
  }

  void eyebrow(Component label) {
    rows.add(
        row(
            null,
            label.copy(),
            Component.empty(),
            List.of(),
            true,
            null,
            false,
            0,
            null,
            ClientTheme.TextRole.ACTIVE));
  }

  void section(String id, Component label) {
    rows.add(row(null, label, Component.empty(), List.of(), true, id, false, 0, null));
  }

  void anchor(String id) {
    rows.add(row(null, Component.empty(), Component.empty(), List.of(), false, id, false, 0, null));
  }

  void row(Component label, Component summary, AbstractWidget... controls) {
    row(null, label, summary, controls);
  }

  void row(String key, Component label, Component summary, AbstractWidget... controls) {
    rows.add(row(key, label, summary, List.of(controls), false, null, false, 0, null));
  }

  void anchorRow(String key, Component label, Component summary, AbstractWidget... controls) {
    rows.add(row(key, label, summary, List.of(controls), false, key, false, 0, null));
  }

  private final java.util.Map<Row, Boolean> blocks = new java.util.IdentityHashMap<>();
  private final java.util.Map<Row, Integer> gaps = new java.util.IdentityHashMap<>();
  private final java.util.Map<AbstractWidget, String> controlIds =
      new java.util.IdentityHashMap<>();
  private final java.util.Map<AbstractWidget, Component> controlHelp =
      new java.util.IdentityHashMap<>();

  void blockField(String key, Component label, Component summary, AbstractWidget... controls) {
    var block = row(key, label, summary, List.of(controls), false, key, true, 0, null);
    rows.add(block);
    blocks.put(block, true);
  }

  record ActionPart(
      String key, AbstractWidget control, Component help, Component reason, ClientTheme theme) {
    ActionPart(String key, AbstractWidget control, Component help) {
      this(key, control, help, Component.empty(), null);
    }

    ActionPart(String key, AbstractWidget control, Component help, ClientTheme theme) {
      this(key, control, help, Component.empty(), theme);
    }
  }

  void actionFlow(String key, List<ActionPart> parts) {
    var support = new ArrayList<ActionHelp.Part>();
    for (var part : parts) {
      if (part.theme() != null) controlThemes.put(part.control(), part.theme());
      controlIds.put(part.control(), part.key());
      controlHelp.put(
          part.control(),
          new ActionHelp.Part(part.control().getMessage(), part.help(), part.reason())
              .combinedHelp());
      var selected = part.theme() == null ? currentTheme : part.theme();
      support.add(
          new ActionHelp.Part(
              actionText(selected, ClientTheme.TextRole.SUPPORT, part.control().getMessage()),
              actionText(selected, ClientTheme.TextRole.SUPPORT, part.help()),
              actionText(selected, ClientTheme.TextRole.SUPPORT, part.reason())));
    }
    var summary = ActionHelp.summarize(support);
    var block =
        row(
            key,
            Component.empty(),
            summary,
            parts.stream().map(ActionPart::control).toList(),
            false,
            key,
            false,
            0,
            null);
    rows.add(block);
    blocks.put(block, false);
  }

  private static Component actionText(
      ClientTheme theme, ClientTheme.TextRole role, Component value) {
    var styled = theme.text(role, value);
    return styled.getStyle().getColor() == null
        ? styled.copy().withStyle(style -> style.withColor(theme.color(role)))
        : styled;
  }

  void sectionGap() {
    var gap =
        row(null, Component.empty(), Component.empty(), List.of(), false, null, false, 0, null);
    rows.add(gap);
    gaps.put(gap, currentTheme.values().value(ThemeValues.Role.SPACE_SECTION));
  }

  void field(String key, Component label, Component summary, AbstractWidget... controls) {
    relatedField(key, null, label, summary, controls);
  }

  void relatedField(
      String key,
      String relationship,
      Component label,
      Component summary,
      AbstractWidget... controls) {
    rows.add(row(key, label, summary, List.of(controls), false, key, true, 0, relationship));
  }

  /** A measured flow of actual buttons, without repeating their labels beside them. */
  void actions(String key, AbstractWidget... controls) {
    row(key, Component.empty(), Component.empty(), controls);
  }

  void keepTogether(AbstractWidget first, AbstractWidget second) {
    if (!tryKeepTogether(first, second))
      throw new IllegalArgumentException("Joined native controls must be adjacent in one row");
  }

  /** Optional inferred pairing; authored surfaces may omit or rearrange the original controls. */
  boolean tryKeepTogether(AbstractWidget first, AbstractWidget second) {
    if (rows.stream()
        .noneMatch(
            row -> {
              int index = row.controls.indexOf(first);
              return index >= 0
                  && index + 1 < row.controls.size()
                  && row.controls.get(index + 1) == second;
            })) return false;
    joinedControls.add(first);
    return true;
  }

  private java.util.Set<Integer> joins(Row row) {
    var joins = new java.util.HashSet<Integer>();
    for (int i = 0; i + 1 < row.controls.size(); i++)
      if (joinedControls.contains(row.controls.get(i))) joins.add(i);
    return joins;
  }

  void summary(String key, Component summary) {
    for (int i = 0; i < rows.size(); i++) {
      var row = rows.get(i);
      if (key.equals(row.key)) {
        var nextSummary = row.theme.text(ClientTheme.TextRole.SUPPORT, summary);
        if (row.summary.equals(nextSummary)) return;
        rows.set(
            i,
            new Row(
                row.key,
                row.label,
                nextSummary,
                row.controls,
                row.heading,
                row.anchor,
                row.field,
                row.boundary,
                row.relationship,
                row.preferred,
                row.theme,
                row.labelRole,
                row.disclosure,
                row.summaryDisclosure));
        // Initial reference/dependency summaries can change while groups are still appended.
        // finish() measures the complete tree and retains its group-balance checks.
        if (!finished) return;
        var bookmark = bookmark();
        measure();
        restore(bookmark);
        return;
      }
    }
  }

  void finish(float scroll) {
    measure();
    finished = true;
    scrollDistance = Math.clamp(scroll, 0, Math.max(0, extent - height + border));
    position();
  }

  float scroll() {
    return scrollDistance;
  }

  /** The completed rows plus their actual viewport border; no assumed screen height. */
  int naturalHeight() {
    if (!finished) throw new IllegalStateException("Finish the panel before measuring its offer");
    return Math.addExact(extent, border);
  }

  boolean isNavigation() {
    return navigation;
  }

  void highlight(String id) {
    highlighted = id;
  }

  String highlighted() {
    return highlighted;
  }

  private float maximumScroll() {
    return Math.max(0, extent - height + border);
  }

  void jump(String section) {
    scrollDistance = sections.jump(section, maximumScroll());
    position();
  }

  boolean focusRow(String id) {
    if (!finished) return false;
    for (var row : rows)
      if (java.util.Objects.equals(row.key, id) && row.boundary == 0) {
        jump(id);
        focusFirst(row.controls);
        highlight(id);
        return true;
      }
    return false;
  }

  boolean focusGroup(String id) {
    int first = -1;
    for (int index = 0; index < rows.size(); index++)
      if (rows.get(index).boundary == 1 && java.util.Objects.equals(rows.get(index).key, id)) {
        first = index;
        break;
      }
    if (first < 0 || !finished) return false;
    jump(id);
    var owned = new ArrayList<AbstractWidget>();
    int depth = 1;
    for (int index = first + 1; index < rows.size(); index++) {
      var row = rows.get(index);
      depth += row.boundary;
      if (depth == 0) break;
      owned.addAll(row.controls);
    }
    focusFirst(owned);
    highlight(id);
    return true;
  }

  String activeSection() {
    return sections.active(scrollDistance, maximumScroll());
  }

  SectionNavigation.Bookmark bookmark() {
    return sections.remember(scrollDistance, maximumScroll());
  }

  void restore(SectionNavigation.Bookmark bookmark) {
    scrollDistance = sections.restore(bookmark, maximumScroll());
    position();
  }

  String focusKey() {
    return positions.stream()
        .filter(p -> p.widget == getFocused())
        .map(Positioned::key)
        .filter(java.util.Objects::nonNull)
        .findFirst()
        .orElse(null);
  }

  String rememberedFocusKey() {
    var current = focusKey();
    if (current != null) {
      rememberedFocus = current;
      // Preserve the identity that actually held focus even if a source just disabled it.
      // The replacement panel resolves its current native availability or declared fallback.
      return current;
    }
    return positions.stream()
            .anyMatch(
                p ->
                    (p.widget.active || restorePending)
                        && p.widget.visible
                        && java.util.Objects.equals(p.key, rememberedFocus))
        ? rememberedFocus
        : null;
  }

  void rememberFocus(String key) {
    // A replacement may remember the body target while another pane owns keyboard focus.
    // rememberedFocusKey() still checks that the target exists and is available.
    rememberedFocus = key;
  }

  private final java.util.Map<String, java.util.List<String>> focusRedirects =
      new java.util.LinkedHashMap<>();

  void redirectFocus(String retiredAnchor, String liveAnchor) {
    var targets =
        focusRedirects.computeIfAbsent(retiredAnchor, ignored -> new java.util.ArrayList<>());
    if (!targets.contains(liveAnchor)) targets.add(liveAnchor);
  }

  static boolean editingText(
      net.minecraft.client.gui.components.events.ContainerEventHandler host) {
    net.minecraft.client.gui.components.events.GuiEventListener current = host.getFocused();
    for (int depth = 0; current != null && depth < 64; depth++) {
      if (current instanceof net.minecraft.client.gui.components.EditBox) return true;
      if (!(current
          instanceof net.minecraft.client.gui.components.events.ContainerEventHandler parent))
        return false;
      current = parent.getFocused();
    }
    return false;
  }

  void restoreFocus(String key) {
    selectFocus(key, false);
  }

  /** Explicit focus navigation reveals its target; reflow restoration retains the bookmark. */
  void revealFocus(String key) {
    selectFocus(key, true);
  }

  private void selectFocus(String key, boolean reveal) {
    final String requestedKey = key;
    if (key != null
        && positions.stream()
            .noneMatch(
                p ->
                    requestedKey.equals(p.key)
                        && p.widget.visible
                        && p.widget.active
                        && allowed(p.widget))) {
      for (var redirect : focusRedirects.entrySet())
        if (key.equals(redirect.getKey()) || key.startsWith(redirect.getKey() + "/")) {
          key =
              redirect.getValue().stream()
                  .map(target -> fieldFocus(target, null))
                  .filter(java.util.Objects::nonNull)
                  .findFirst()
                  .orElse(requestedKey);
          break;
        }
    }
    final String restoredKey = key;
    if (key != null)
      positions.stream()
          .filter(p -> restoredKey.equals(p.key) && p.widget.visible && allowed(p.widget))
          .findFirst()
          .ifPresent(
              p -> {
                rememberedFocus = restoredKey;
                restorePending = !p.widget.active;
                if (p.widget.active) {
                  focus(p.widget, reveal);
                  p.widget.setFocused(true);
                }
              });
  }

  String fieldFocus(String anchor, AbstractWidget preferred) {
    return positions.stream()
        .filter(
            p ->
                p.widget.active
                    && p.widget.visible
                    && allowed(p.widget)
                    && p.key != null
                    && (preferred == null ? p.key.startsWith(anchor + "/") : p.widget == preferred))
        .map(Positioned::key)
        .findFirst()
        .orElse(null);
  }

  void focusVisibleControl() {
    position();
    positions.stream()
        .map(Positioned::widget)
        .filter(
            widget ->
                widget.active
                    && widget.visible
                    && allowed(widget)
                    && widget.getY() >= top + border
                    && widget.getY() + widget.getHeight() <= bottom - border)
        .findFirst()
        .ifPresent(
            widget -> {
              setFocused(widget);
              widget.setFocused(true);
            });
  }

  boolean focusFirst(java.util.Collection<? extends GuiEventListener> owned) {
    var target =
        positions.stream()
            .filter(
                at ->
                    owned.contains(at.widget)
                        && at.widget.active
                        && at.widget.visible
                        && at.key != null)
            .findFirst();
    if (target.isEmpty()) return false;
    revealFocus(target.orElseThrow().key);
    return getFocused() == target.orElseThrow().widget;
  }

  int contentWidth() {
    return usableWidth();
  }

  private int usableWidth() {
    return Math.max(1, width - 2 * border - SCROLLBAR_GUTTER);
  }

  int visibleRowHeight() {
    return Math.max(1, height - 2 * border);
  }

  /** Outer offer for content inside this viewport's actual framing and declared group depth. */
  static int widthForContent(int contentWidth, ClientTheme theme, int groupDepth) {
    if (contentWidth < 1 || groupDepth < 0 || groupDepth > 8)
      throw new IllegalArgumentException("Invalid measured form content offer");
    return Math.addExact(
        contentWidth,
        Math.addExact(
            2 * VIEWPORT_BORDER + SCROLLBAR_GUTTER,
            Math.multiplyExact(
                2 * groupDepth, theme.values().value(ThemeValues.Role.SPACE_CONTENT))));
  }

  private record MeasuredAnchor(String id, int y) {}

  private final List<MeasuredAnchor> measuredAnchors = new ArrayList<>();

  // Nested adaptive remeasurement is bounded independently of viewport size and native effects.
  private int remainingMeasurements;

  private void measure() {
    remainingMeasurements = 65_536;
    positions.clear();
    measuredAnchors.clear();
    layout.clear();
    outlines.clear();
    backgrounds.clear();
    clips.clear();
    popupAnchors.clear();
    paintClips.clear();
    widgetClips.clear();
    measuredWidths.clear();
    layoutProblems.clear();
    artworkLayout.clear();
    measuredEnds.clear();
    viewportHeights.clear();
    sections = new SectionNavigation();
    var open = new java.util.ArrayDeque<Integer>();
    for (int i = 0; i < rows.size(); i++) {
      if (rows.get(i).boundary == 2) open.push(i);
      else if (rows.get(i).boundary == -2) {
        if (open.isEmpty()) throw new IllegalStateException("Unmatched measured container");
        measuredEnds.put(open.pop(), i);
      }
    }
    if (!open.isEmpty()) throw new IllegalStateException("Unclosed measured container");
    extent =
        Math.max(1, measureSequence(0, rows.size(), 0, 0, usableWidth(), 0, visibleRowHeight()));
    measureClips();
    if (!widgetClips.isEmpty()) position();
    if (getFocused() != null && positions.stream().noneMatch(at -> at.widget == getFocused()))
      setFocused((GuiEventListener) null);
    for (var anchor : measuredAnchors) sections.add(anchor.id(), anchor.y());
  }

  private int measureSequence(
      int from, int to, int left, int top, int wrap, int depth, int availableHeight) {
    var flexible = new ArrayList<Row>();
    for (int i = from; i < to; i++) {
      if (--remainingMeasurements < 0)
        throw new IllegalStateException("Measured layout exceeds 65536 row visits");
      var row = rows.get(i);
      if (row.boundary == 2) {
        i = measuredEnds.get(i);
        continue;
      }
      if (viewportOffers.containsKey(row)) flexible.add(row);
    }
    if (flexible.isEmpty())
      return measureSequencePass(from, to, left, top, wrap, depth, availableHeight);
    if (flexible.size() > 64)
      throw new IllegalStateException("A column exceeds 64 flexible viewports");
    var before = measuredSlice();
    int minima = 0;
    for (var row : flexible) {
      int low = viewportOffers.get(row).minimum();
      viewportHeights.put(row, low);
      minima = Math.addExact(minima, low);
    }
    int natural = measureSequencePass(from, to, left, top, wrap, depth, availableHeight);
    int remainder = Math.max(0, availableHeight - (natural - minima));
    var allocated = UiLayout.column(flexible.stream().map(viewportOffers::get).toList(), remainder);
    boolean changed = false;
    for (int i = 0; i < flexible.size(); i++) {
      var row = flexible.get(i);
      int next = allocated.heights().get(i);
      changed |= viewportHeights.put(row, next) != next;
    }
    if (!changed) return natural;
    discardSlice(before);
    return measureSequencePass(from, to, left, top, wrap, depth, availableHeight);
  }

  private int measureSequencePass(
      int from, int to, int left, int top, int wrap, int depth, int availableHeight) {
    if (depth > 16) throw new IllegalStateException("Measured containers exceed depth 16");
    int y = top;
    var frames = new java.util.ArrayDeque<Frame>();
    for (int i = from; i < to; i++) {
      if (--remainingMeasurements < 0)
        throw new IllegalStateException("Measured layout exceeds 65536 row visits");
      var row = rows.get(i);
      if (row.boundary == -2) throw new IllegalStateException("Unmatched measured container");
      if (row.boundary == 2) {
        int inset =
            frames.isEmpty()
                ? left
                : Math.min(
                    frames.peek().left
                        + frames.peek().theme.values().value(ThemeValues.Role.SPACE_CONTENT),
                    left + (wrap - 1) / 2);
        int available = Math.max(1, wrap - 2 * (inset - left));
        int end = measuredEnds.get(i);
        y =
            Math.addExact(
                y, measureContainer(i, end, inset, y, available, depth + 1, availableHeight));
        i = end;
        continue;
      }
      if (row.boundary == 1) {
        if (frames.size() >= 8) throw new IllegalStateException("Settings groups exceed depth 8");
        y += 4;
        int edge =
            frames.isEmpty()
                ? left
                : Math.min(
                    Math.addExact(
                        frames.peek().left,
                        frames.peek().theme.values().value(ThemeValues.Role.SPACE_CONTENT)),
                    left + Math.max(0, (wrap - 1) / 2));
        frames.push(
            new Frame(
                edge,
                Math.max(1, wrap - (edge - left) * 2),
                y + 6 + client.font.lineHeight / 2,
                Math.max(0, Math.min(wrap - (edge - left) * 2 - 16, client.font.width(row.label))),
                row.theme));
      }
      if (gaps.containsKey(row)) {
        y = Math.addExact(y, gaps.get(row));
        continue;
      }
      if (row.boundary == -1) {
        if (frames.isEmpty()) throw new IllegalStateException("Unmatched settings group");
        y += 2;
        var frame = frames.pop();
        outlines.add(
            new Outline(frame.left, frame.width, frame.top, y, frame.labelWidth, frame.theme));
        measuredWidths.add(new MeasuredWidth(frame.left, frame.width));
        y =
            Math.addExact(
                y,
                frame
                    .theme
                    .values()
                    .value(
                        frames.isEmpty()
                            ? ThemeValues.Role.SPACE_SECTION
                            : ThemeValues.Role.SPACE_NESTED_SECTION));
        continue;
      }
      int inset =
          frames.isEmpty()
              ? left
              : (int)
                  Math.min(
                      (long) frames.peek().left
                          + frames.peek().theme.values().value(ThemeValues.Role.SPACE_CONTENT),
                      left + Math.max(0, (wrap - 1) / 2));
      int available = Math.max(1, wrap - (inset - left) * 2);
      var related = new ArrayList<Row>();
      related.add(row);
      if (row.field && row.relationship != null)
        for (int next = i + 1; next < to && related.size() < 3; next++) {
          var candidate = rows.get(next);
          if (!candidate.field || !row.relationship.equals(candidate.relationship)) break;
          related.add(candidate);
        }
      var tracks =
          related.size() > 1
              ? FormGeometry.relatedTracks(
                  related.stream().map(this::minimumWidth).toList(),
                  available,
                  row.theme.values().value(ThemeValues.Role.SPACE_RELATED))
              : List.<FormGeometry.Placement>of();
      if (!tracks.isEmpty()) {
        int shared = 0;
        for (int index = 0; index < related.size(); index++) {
          var at = tracks.get(index);
          shared = Math.max(shared, measureRow(related.get(index), inset + at.x(), y, at.width()));
        }
        for (var member : related) alignControls(member, shared);
        i += related.size() - 1;
        y =
            Math.addExact(
                y, Math.addExact(shared, row.theme.values().value(ThemeValues.Role.SPACE_FIELD)));
      } else {
        for (var member : related) {
          int measured = measureRow(member, inset, y, available);
          y =
              Math.addExact(
                  y,
                  Math.addExact(
                      measured,
                      member.heading || measured == 0
                          ? 0
                          : member
                              .theme
                              .values()
                              .value(
                                  navigation
                                      ? ThemeValues.Role.SPACE_INLINE
                                      : ThemeValues.Role.SPACE_FIELD)));
        }
        i += related.size() - 1;
      }
    }
    if (!frames.isEmpty()) throw new IllegalStateException("Unclosed settings group");
    return y - top;
  }

  private int measureContainer(
      int start, int end, int left, int top, int width, int depth, int availableHeight) {
    int from = measuredWidths.size(), problems = layoutProblems.size();
    int natural = measureContainerContent(start, end, left, top, width, depth, availableHeight);
    var marker = rows.get(start);
    var spec = measuredGroups.get(marker);
    MeasuredWidth measured;
    if (spec instanceof UiLayout.FrameSpec frame) {
      var at = UiLayout.frame(frame, width);
      measured = new MeasuredWidth(Math.addExact(left, at.x()), at.width());
    } else if (spec instanceof UiLayout.Insets edges) {
      boolean refused =
          layoutProblems.subList(problems, layoutProblems.size()).stream()
              .anyMatch(problem -> problem.marker() == marker);
      var child = measuredWidth(from, Math.addExact(left, edges.left()));
      measured =
          refused
              ? new MeasuredWidth(left, width)
              : new MeasuredWidth(
                  Math.subtractExact(child.x(), edges.left()),
                  Math.addExact(child.width(), edges.horizontal()));
    } else measured = measuredWidth(from, left);
    measuredWidths.subList(from, measuredWidths.size()).clear();
    measuredWidths.add(measured);
    return natural;
  }

  private int measureContainerContent(
      int start, int end, int left, int top, int width, int depth, int availableHeight) {
    var spec = measuredGroups.get(rows.get(start));
    if (spec == PopupAnchorSpec.INSTANCE) {
      int from = measuredWidths.size();
      int natural = measureSequence(start + 1, end, left, top, width, depth, availableHeight);
      var child = measuredWidth(from, left);
      var admissions = new ArrayList<UiDisclosure>();
      for (int row = start; row < end; row++) admissions.add(rows.get(row).disclosure());
      popupAnchors.add(
          new PopupAnchorLayout(
              rows.get(start),
              new FormGeometry.Placement(child.x(), top, child.width(), natural),
              start,
              end,
              UiDisclosure.all(admissions, disclosureLimit)));
      return natural;
    }
    if (spec instanceof ClipSpec crop) {
      var before = measuredSlice();
      int from = measuredWidths.size();
      int natural = measureSequence(start + 1, end, left, top, width, depth, availableHeight);
      var child = measuredWidth(from, left);
      clips.add(
          new ClipLayout(
              rows.get(start),
              new FormGeometry.Placement(child.x(), top, child.width(), natural),
              crop.insets(),
              before,
              measuredSlice(),
              start,
              end));
      return natural;
    }
    if (spec instanceof BackgroundSpec background) {
      var marker = rows.get(start);
      int index = backgrounds.size();
      int argb = marker.theme.values().value(background.color());
      // Reserve the parent before measuring nested decoration: paint order follows wrapper order.
      backgrounds.add(new BackgroundLayout(marker, left, top, width, 0, argb));
      int from = measuredWidths.size();
      int natural = measureSequence(start + 1, end, left, top, width, depth, availableHeight);
      var bounds = measuredWidth(from, left);
      backgrounds.set(
          index, new BackgroundLayout(marker, bounds.x(), top, bounds.width(), natural, argb));
      return natural;
    }
    if (spec instanceof UiLayout.Insets edges) {
      var offer = contentOffer(start, end, depth);
      var plan = UiLayout.padding(edges, width, availableHeight, offer.minimum());
      if (plan instanceof UiLayout.PaddingRefused) {
        var marker = rows.get(start);
        var hidden = new java.util.HashSet<String>();
        for (int i = start + 1; i < end; i++)
          if (rows.get(i).key != null) hidden.add(rows.get(i).key);
        Row notice;
        var previous = currentTheme;
        try {
          currentTheme = marker.theme;
          notice =
              row(
                  marker.key + ":padding-unavailable",
                  Component.translatableWithFallback(
                      "reform.ui.padding_unavailable", "This content cannot fit its spacing."),
                  Component.translatableWithFallback(
                      "reform.ui.padding_unavailable.help",
                      "Widen the window or reduce the declared spacing."),
                  List.of(),
                  false,
                  null,
                  false,
                  0,
                  null);
        } finally {
          currentTheme = previous;
        }
        layoutProblems.add(new LayoutProblem(marker, notice, java.util.Set.copyOf(hidden)));
        return measureContentRow(notice, left, top, width);
      }
      var at = (UiLayout.Padded) plan;
      int natural =
          measureSequence(
              start + 1,
              end,
              left + at.contentX(),
              top + at.contentY(),
              at.contentWidth(),
              depth,
              at.contentHeight());
      return edges.outerHeight(natural);
    }
    if (spec instanceof UiLayout.FrameSpec frame) {
      var at = UiLayout.frame(frame, width);
      var before = measuredSlice();
      int outerOffer =
          frame.heightSpec().isEmpty()
              ? availableHeight
              : UiLayout.frameHeight(frame, availableHeight, 0, at.padding()).height();
      int childOffer = Math.max(1, outerOffer - 2 * at.padding());
      int natural =
          measureSequence(
              start + 1,
              end,
              left + at.contentX(),
              top + at.padding(),
              at.contentWidth(),
              depth,
              childOffer);
      var vertical = UiLayout.frameHeight(frame, availableHeight, natural, at.padding());
      int dy = vertical.contentY() - at.padding();
      if (dy != 0) translateSlice(before, measuredSlice(), dy);
      return vertical.height();
    }
    if (spec == Cell.INSTANCE)
      return measureSequence(start + 1, end, left, top, width, depth, availableHeight);
    if (!(spec instanceof UiLayout.Row
        || spec instanceof UiLayout.Browser
        || spec instanceof GridGeometry))
      throw new IllegalStateException("Missing layout specification");
    var cells = new ArrayList<Integer>();
    for (int i = start + 1; i < end; ) {
      if (measuredGroups.get(rows.get(i)) != Cell.INSTANCE)
        throw new IllegalStateException("A measured row needs explicit child cells");
      cells.add(i);
      i = measuredEnds.get(i) + 1;
    }
    var offers = cells.stream().map(i -> containerOffer(i, measuredEnds.get(i), depth)).toList();
    if (spec instanceof GridGeometry grid)
      return measureGrid(grid, cells, offers, left, top, width, depth, availableHeight);
    var row = spec instanceof UiLayout.Browser browser ? browser.row() : (UiLayout.Row) spec;
    var allocation = UiLayout.row(row, offers, width);
    var before = spec instanceof UiLayout.Browser ? measuredSlice() : null;
    int measured = measureCells(cells, allocation, left, top, depth, availableHeight);
    if (!(spec instanceof UiLayout.Browser browser)) return measured;
    var fitted = UiLayout.fitHeight(browser, offers, width, availableHeight, measured, allocation);
    if (fitted == allocation) return measured;
    // This discards only tentative geometry. Nodes, inputs, list anchors and previews remain
    // mounted.
    discardSlice(before);
    return measureCells(cells, fitted, left, top, depth, availableHeight);
  }

  private int measureCells(
      List<Integer> cells,
      UiLayout.Allocation allocation,
      int left,
      int top,
      int depth,
      int availableHeight) {
    int x = left, y = top, height = 0;
    for (int index = 0; index < cells.size(); index++) {
      int cell = cells.get(index);
      int measured =
          measureSequence(
              cell + 1,
              measuredEnds.get(cell),
              x,
              y,
              allocation.widths().get(index),
              depth,
              availableHeight);
      if (allocation.stacked())
        y = Math.addExact(y, measured + (index + 1 < cells.size() ? allocation.gap() : 0));
      else {
        height = Math.max(height, measured);
        x += allocation.widths().get(index) + allocation.gap();
      }
    }
    return allocation.stacked() ? y - top : height;
  }

  private void discardSlice(MeasuredSlice from) {
    for (int i = from.layouts(); i < layout.size(); i++) artworkLayout.remove(layout.get(i).row);
    positions.subList(from.positions(), positions.size()).clear();
    layout.subList(from.layouts(), layout.size()).clear();
    outlines.subList(from.outlines(), outlines.size()).clear();
    backgrounds.subList(from.backgrounds(), backgrounds.size()).clear();
    clips.subList(from.clips(), clips.size()).clear();
    popupAnchors.subList(from.popupAnchors(), popupAnchors.size()).clear();
    measuredWidths.subList(from.widths(), measuredWidths.size()).clear();
    measuredAnchors.subList(from.anchors(), measuredAnchors.size()).clear();
    layoutProblems.subList(from.problems(), layoutProblems.size()).clear();
  }

  private record MeasuredSlice(
      int positions,
      int layouts,
      int outlines,
      int anchors,
      int problems,
      int backgrounds,
      int widths,
      int clips,
      int popupAnchors) {}

  private MeasuredSlice measuredSlice() {
    return new MeasuredSlice(
        positions.size(),
        layout.size(),
        outlines.size(),
        measuredAnchors.size(),
        layoutProblems.size(),
        backgrounds.size(),
        measuredWidths.size(),
        clips.size(),
        popupAnchors.size());
  }

  // Translate the measured original children, including group decoration and native focus anchors.
  private void translateSlice(MeasuredSlice from, MeasuredSlice to, int dy) {
    for (int i = from.popupAnchors(); i < to.popupAnchors(); i++) {
      var at = popupAnchors.get(i);
      var b = at.bounds();
      popupAnchors.set(
          i,
          new PopupAnchorLayout(
              at.marker(),
              new FormGeometry.Placement(b.x(), Math.addExact(b.y(), dy), b.width(), b.height()),
              at.firstRow(),
              at.lastRow(),
              at.admission()));
    }
    for (int i = from.clips(); i < to.clips(); i++) {
      var at = clips.get(i);
      var b = at.bounds();
      clips.set(
          i,
          new ClipLayout(
              at.marker(),
              new FormGeometry.Placement(b.x(), Math.addExact(b.y(), dy), b.width(), b.height()),
              at.insets(),
              at.from(),
              at.to(),
              at.firstRow(),
              at.lastRow()));
    }
    for (int i = from.backgrounds(); i < to.backgrounds(); i++) {
      var at = backgrounds.get(i);
      backgrounds.set(
          i,
          new BackgroundLayout(
              at.marker, at.x, Math.addExact(at.y, dy), at.width, at.height, at.argb));
    }
    for (int i = from.positions(); i < to.positions(); i++) {
      var at = positions.get(i);
      positions.set(
          i, new Positioned(at.widget, at.x, Math.addExact(at.y, dy), at.key, at.width, at.height));
    }
    for (int i = from.layouts(); i < to.layouts(); i++) {
      var at = layout.get(i);
      layout.set(
          i,
          new Layout(
              at.row,
              at.x,
              Math.addExact(at.y, dy),
              at.height,
              at.width,
              at.textWidth,
              at.textY,
              at.summaryY,
              at.stacked,
              at.metadataY,
              at.metadata));
      var art = artworkLayout.get(at.row);
      if (art != null)
        artworkLayout.put(
            at.row,
            new ArtworkLayout(
                art.row,
                art.content,
                art.x,
                Math.addExact(art.y, dy),
                art.width,
                art.height,
                art.leadingWidth,
                art.leadingHeight));
    }
    for (int i = from.outlines(); i < to.outlines(); i++) {
      var at = outlines.get(i);
      outlines.set(
          i,
          new Outline(
              at.left,
              at.width,
              Math.addExact(at.top, dy),
              Math.addExact(at.bottom, dy),
              at.labelWidth,
              at.theme));
    }
    for (int i = from.anchors(); i < to.anchors(); i++) {
      var at = measuredAnchors.get(i);
      measuredAnchors.set(i, new MeasuredAnchor(at.id, Math.addExact(at.y, dy)));
    }
  }

  private int measureGrid(
      GridGeometry grid,
      List<Integer> cells,
      List<UiLayout.Offer> offers,
      int left,
      int top,
      int width,
      int depth,
      int availableHeight) {
    var plan = UiGrid.plan(grid.grid(), grid.cells(), offers, width);
    var heights = new ArrayList<Integer>();
    var slices = new ArrayList<MeasuredSlice>();
    for (int i = 0; i < cells.size(); i++) {
      slices.add(measuredSlice());
      int cell = cells.get(i);
      var at = plan.placements().get(i);
      heights.add(
          measureSequence(
              cell + 1,
              measuredEnds.get(cell),
              left + at.x(),
              top,
              at.width(),
              depth,
              availableHeight));
    }
    slices.add(measuredSlice());
    var placed = UiGrid.arrange(plan, heights);
    for (int i = 0; i < cells.size(); i++)
      translateSlice(slices.get(i), slices.get(i + 1), placed.tops().get(i));
    return placed.height();
  }

  private UiLayout.Offer containerOffer(int start, int end, int depth) {
    if (depth > 16) throw new IllegalStateException("Measured containers exceed depth 16");
    if (measuredGroups.get(rows.get(start)) instanceof UiLayout.FrameSpec ownFrame)
      return ownFrame.frame().width();
    var content = contentOffer(start, end, depth);
    return measuredGroups.get(rows.get(start)) instanceof UiLayout.Insets edges
        ? UiLayout.paddedOffer(edges, content)
        : content;
  }

  private UiLayout.Offer contentOffer(int start, int end, int depth) {
    if (depth > 16) throw new IllegalStateException("Measured containers exceed depth 16");
    if (end == measuredEnds.getOrDefault(start + 1, -2) + 1)
      return containerOffer(start + 1, end - 1, depth + 1);
    int minimum = 1, groups = 0;
    for (int i = start + 1; i < end; i++) {
      var row = rows.get(i);
      if (row.boundary == 2) {
        minimum = Math.max(minimum, containerOffer(i, measuredEnds.get(i), depth + 1).minimum());
        i = measuredEnds.get(i);
      } else if (row.boundary == 1) groups++;
      else if (row.boundary == -1) groups--;
      else if (!gaps.containsKey(row))
        minimum =
            Math.max(
                minimum,
                (int)
                    Math.min(
                        UiLayout.LIMIT,
                        (long) minimumWidth(row)
                            + 2L
                                * Math.max(0, groups)
                                * row.theme.values().value(ThemeValues.Role.SPACE_CONTENT)));
    }
    return UiLayout.Offer.flexible(minimum, minimum);
  }

  int fieldWidth() {
    return usableWidth() - (rows.stream().mapToInt(Row::boundary).sum() > 0 ? 16 : 0);
  }

  private void alignControls(Row row, int sharedHeight) {
    for (int i = 0; i < layout.size(); i++) {
      var at = layout.get(i);
      if (at.row != row) continue;
      int delta = sharedHeight - at.height;
      if (delta == 0) return;
      var artwork = artworkLayout.get(row);
      if (artwork != null)
        artworkLayout.put(
            row,
            new ArtworkLayout(
                row,
                artwork.content,
                artwork.x,
                artwork.y,
                artwork.width,
                sharedHeight,
                artwork.leadingWidth,
                artwork.leadingHeight));
      int offset = at.stacked ? delta : delta / 2;
      var facts = entryFactWidgets.getOrDefault(row.key, List.of());
      for (int j = 0; j < positions.size(); j++) {
        var position = positions.get(j);
        // Footer widgets follow the full row growth, independently of control centering.
        int shift =
            row.controls.contains(position.widget)
                ? offset
                : facts.contains(position.widget) ? delta : 0;
        if (shift != 0)
          positions.set(
              j,
              new Positioned(
                  position.widget,
                  position.x,
                  position.y + shift,
                  position.key,
                  position.width,
                  position.height));
      }
      layout.set(
          i,
          new Layout(
              row,
              at.x,
              at.y,
              sharedHeight,
              at.width,
              at.textWidth,
              at.textY + (at.stacked ? 0 : delta / 2),
              at.summaryY,
              at.stacked,
              at.metadataY + delta,
              at.metadata));
      return;
    }
  }

  private int minimumWidth(Row row) {
    int leading =
        entryArtwork.containsKey(row.key)
            ? entryArtwork.get(row.key).leadingOffer().map(FormGeometry.Size::width).orElse(0)
            : 0;
    return (int)
        Math.min(
            UiLayout.LIMIT,
            (leading == 0
                    ? 0L
                    : (long) leading + row.theme.values().value(ThemeValues.Role.SPACE_INLINE))
                + Math.max(
                    Math.min(
                        client.font.width(row.label),
                        row.theme.values().value(ThemeValues.Role.MEASURE_LABEL_PREFERRED_LIMIT)),
                    Math.max(
                        1,
                        FormGeometry.minimumControlWidth(
                            row.preferred,
                            row.theme.values().value(ThemeValues.Role.SPACE_INLINE),
                            joins(row)))));
  }

  private record TextMeasure(int summaryY, int height) {}

  private TextMeasure textMeasure(Row row, int width) {
    int label =
        row.label.getString().isEmpty()
            ? 0
            : client.font.split(row.label, width).size() * client.font.lineHeight;
    int summary =
        label
            + (row.summary.getString().isEmpty()
                ? 0
                : row.theme.values().value(ThemeValues.Role.SPACE_TEXT));
    int height =
        summary
            + (row.summary.getString().isEmpty()
                ? 0
                : client.font.split(row.summary, width).size() * client.font.lineHeight);
    return new TextMeasure(summary, height);
  }

  private int measureRow(Row row, int left, int y, int wrap) {
    int natural = measureRowContent(row, left, y, wrap);
    if (natural > 0) measuredWidths.add(new MeasuredWidth(left, wrap));
    return natural;
  }

  private int measureRowContent(Row row, int left, int y, int wrap) {
    var artwork = entryArtwork.get(row.key);
    if (artwork == null) return measureContentRow(row, left, y, wrap);
    int leading =
        artwork.leadingOffer().map(size -> Math.min(size.width(), Math.max(0, wrap / 4))).orElse(0);
    int leadingHeight =
        leading == 0
            ? 0
            : artwork
                .leadingOffer()
                .map(size -> Math.max(1, size.height() * leading / size.width()))
                .orElse(0);
    int offset =
        leading == 0
            ? 0
            : Math.min(wrap - 1, leading + row.theme.values().value(ThemeValues.Role.SPACE_INLINE));
    int height =
        Math.max(
            leadingHeight, measureContentRow(row, left + offset, y, Math.max(1, wrap - offset)));
    alignControls(row, height);
    artworkLayout.put(
        row, new ArtworkLayout(row, artwork, left, y, wrap, height, leading, leadingHeight));
    return height;
  }

  private int measureContentRow(Row row, int left, int y, int wrap) {
    if (row.anchor != null) measuredAnchors.add(new MeasuredAnchor(row.anchor, y));
    if (row.heading) {
      int height = 12 + client.font.split(row.label, wrap).size() * client.font.lineHeight;
      layout.add(new Layout(row, left, y + 6, height, wrap, wrap, 0, 0, false));
      return height;
    }
    if (navigation
        && row.controls.size() == 1
        && !(row.controls.getFirst() instanceof NativeGraphicWidget)) {
      var button = row.controls.getFirst();
      button.setWidth(wrap);
      button.setHeight(
          Math.max(
              row.theme.values().value(ThemeValues.Role.CONTROL_HEIGHT),
              client
                          .font
                          .split(
                              button instanceof NavigationButton ? button.getMessage() : row.label,
                              button instanceof NavigationButton nav
                                  ? nav.labelWidth()
                                  : Math.max(1, wrap - 8))
                          .size()
                      * client.font.lineHeight
                  + 10));
      positions.add(new Positioned(button, left, y, row.key, wrap, button.getHeight()));
      layout.add(new Layout(row, left, y, button.getHeight(), wrap, wrap, 0, 0, false));
      return button.getHeight();
    }
    int preferredText =
        row.label.getString().isEmpty() && row.summary.getString().isEmpty()
            ? 0
            : Math.max(
                row.theme.values().value(ThemeValues.Role.MEASURE_TEXT_MINIMUM),
                Math.min(
                    row.theme.values().value(ThemeValues.Role.MEASURE_TEXT_PREFERRED_LIMIT),
                    Math.max(client.font.width(row.label), client.font.width(row.summary))));
    var preferred = row.preferred;
    if (viewportHeights.containsKey(row))
      preferred =
          List.of(
              new FormGeometry.Size(
                  row.controls.getFirst() instanceof NativeGraphicWidget
                      ? wrap
                      : preferred.getFirst().width(),
                  viewportHeights.get(row)));
    var joined = joins(row);
    var tracks =
        blocks.containsKey(row)
            ? FormGeometry.blockTracks(
                wrap,
                preferred,
                row.theme.values().value(ThemeValues.Role.SPACE_INLINE),
                joined,
                blocks.get(row))
            : FormGeometry.fieldTracks(
                wrap,
                preferredText,
                preferred,
                row.theme.values().value(ThemeValues.Role.SPACE_CONTENT),
                joined,
                row.theme.values().value(ThemeValues.Role.SPACE_INLINE));
    var text = textMeasure(row, Math.max(1, tracks.textWidth()));
    if (row.field && !tracks.stacked() && !row.controls.isEmpty()) {
      var alternative = textMeasure(row, wrap);
      int controlsHeight =
          FormGeometry.controls(
                  preferred, wrap, row.theme.values().value(ThemeValues.Role.SPACE_INLINE), joined)
              .height();
      int stackedHeight =
          alternative.height()
              + (alternative.height() > 0 && controlsHeight > 0
                  ? row.theme.values().value(ThemeValues.Role.SPACE_TEXT)
                  : 0)
              + controlsHeight;
      if (stackedHeight < Math.max(text.height(), tracks.controls().height())) {
        tracks =
            FormGeometry.fieldTracks(
                wrap,
                wrap,
                preferred,
                row.theme.values().value(ThemeValues.Role.SPACE_CONTENT),
                joined,
                row.theme.values().value(ThemeValues.Role.SPACE_INLINE));
        text = alternative;
      }
    }
    boolean stacked = tracks.stacked();
    int textWidth = Math.max(1, tracks.textWidth());
    int summaryY = text.summaryY();
    int textHeight = text.height();
    int start = tracks.controlsX();
    var controlLayout = tracks.controls();
    int controlHeight = controlLayout.height();
    int height =
        stacked && controlHeight > 0 && textHeight > 0
            ? textHeight + row.theme.values().value(ThemeValues.Role.SPACE_TEXT) + controlHeight
            : Math.max(textHeight, controlHeight);
    int actionY =
        stacked && textHeight > 0
            ? y + textHeight + row.theme.values().value(ThemeValues.Role.SPACE_TEXT)
            : y + (height - controlHeight) / 2;
    for (int index = 0; index < row.controls.size(); index++) {
      var widget = row.controls.get(index);
      var at = controlLayout.placements().get(index);
      ControlSizing.resize(widget, at.width());
      widget.setHeight(at.height());
      var controlId = controlIds.get(widget);
      if (controlId != null) measuredAnchors.add(new MeasuredAnchor(controlId, actionY + at.y()));
      positions.add(
          new Positioned(
              widget,
              left + start + at.x(),
              actionY + at.y(),
              controlId != null ? controlId + "/0" : row.key == null ? null : row.key + "/" + index,
              at.width(),
              at.height()));
    }
    var metadata = entryFactsCaption(row.key);
    int metadataY =
        height
            + (metadata.getString().isEmpty()
                ? 0
                : row.theme.values().value(ThemeValues.Role.SPACE_TEXT));
    int totalHeight = metadataY + measureEntryFacts(row, left, y + metadataY, wrap);
    layout.add(
        new Layout(
            row,
            left,
            y,
            totalHeight,
            wrap,
            textWidth,
            stacked ? 0 : (height - textHeight) / 2,
            summaryY,
            stacked,
            metadataY,
            metadata));
    return totalHeight;
  }

  private void position() {
    for (var at : positions) {
      at.widget.setPosition(left + border + at.x, top + border + at.y - (int) scrollDistance);
      if (at.widget instanceof ChoiceListWidget list) list.assignedViewportHeight();
      ControlSizing.geometryFailure(at.widget, false);
    }
  }

  private FormGeometry.Placement screenClip(FormGeometry.Placement clip) {
    return new FormGeometry.Placement(
        left + border + clip.x(),
        top + border + clip.y() - (int) scrollDistance,
        clip.width(),
        clip.height());
  }

  private ComponentPath clippedFocus(
      GuiEventListener target, net.minecraft.client.gui.navigation.FocusNavigationEvent event) {
    var clip = target instanceof AbstractWidget widget ? widgetClips.get(widget) : null;
    if (clip == null) return target.nextFocusPath(event);
    if (!clip.disclosure().allowed() || clip.bounds().isEmpty()) return null;
    return NativeClipFocus.within(
        screenClip(clip.bounds().orElseThrow()), () -> target.nextFocusPath(event));
  }

  private boolean clearClippedChildFocus(GuiEventListener target, ClipState clip) {
    if (clip == null || clip.bounds().isEmpty()) return false;
    var bounds = screenClip(clip.bounds().orElseThrow());
    var current = target;
    for (int depth = 0;
        depth < 64
            && current
                instanceof net.minecraft.client.gui.components.events.ContainerEventHandler parent;
        depth++) {
      var child = parent.getFocused();
      if (child == null) return false;
      if ((child instanceof AbstractWidget
              || !(child
                  instanceof net.minecraft.client.gui.components.events.ContainerEventHandler))
          && !NativeClipFocus.visible(child, bounds)) {
        parent.setFocused((GuiEventListener) null);
        parent.setDragging(false);
        return true;
      }
      current = child;
    }
    return false;
  }

  boolean completionAnchor(AbstractWidget input) {
    if (positions.stream().noneMatch(at -> at.widget == input)) return false;
    position();
    var clip = widgetClips.get(input);
    if (clip != null) {
      if (!clip.disclosure().allowed() || clip.bounds().isEmpty()) return false;
      var at = positions.stream().filter(p -> p.widget() == input).findFirst().orElseThrow();
      if (!clip.bounds()
          .orElseThrow()
          .contains(
              new FormGeometry.Placement(at.x(), at.y(), input.getWidth(), input.getHeight())))
        return false;
    }
    return input.getY() >= top + border && input.getY() + input.getHeight() <= bottom - border;
  }

  @Override
  protected int getContentHeight() {
    return extent;
  }

  @Override
  protected void drawBackground(FormCanvas graphics, float tick) {
    graphics.fill(
        left,
        top,
        right,
        bottom,
        baseTheme
            .values()
            .value(
                navigation ? ThemeValues.Role.SURFACE_NAVIGATION : ThemeValues.Role.SURFACE_FORM));
  }

  @Override
  protected void drawPanel(FormCanvas graphics, int relativeY, int mx, int my) {
    position();
    for (var background : backgrounds) {
      if (!background.marker.disclosure.allowed()) continue;
      if (!beginPaintClip(graphics, background, relativeY)) continue;
      try {
        int y = relativeY + background.y;
        if (y + background.height <= top || y >= bottom) continue;
        int x = left + border + background.x;
        graphics.fill(x, y, x + background.width, y + background.height, background.argb);

      } finally {
        endPaintClip(graphics, background);
      }
    }
    for (var outline : outlines) {
      if (!beginPaintClip(graphics, outline, relativeY)) continue;
      try {
        int x = left + border + outline.left, edge = x + outline.width - 1;
        int y = relativeY + outline.top, end = relativeY + outline.bottom;
        if (end < top || y >= bottom) continue;
        int color = outline.theme.values().value(ThemeValues.Role.LINE);
        graphics.vLine(x, y, end, color);
        graphics.vLine(edge, y, end, color);
        graphics.hLine(x, x + 4, y, color);
        if (x + outline.labelWidth + 12 < edge)
          graphics.hLine(x + outline.labelWidth + 12, edge, y, color);
        graphics.hLine(x, edge, end, color);

      } finally {
        endPaintClip(graphics, outline);
      }
    }
    for (var at : layout) {
      var row = at.row;
      if (!row.disclosure.allowed()) continue;
      if (!beginPaintClip(graphics, at, relativeY)) continue;
      try {
        int y = relativeY + at.y;
        if (y + at.height < top || y >= bottom) continue;
        var artwork = artworkLayout.get(row);
        if (artwork != null) {
          int ax = left + border + artwork.x;
          int ay = relativeY + artwork.y;
          var background = artwork.content.background();
          if (background != null)
            drawArtwork(
                graphics,
                background,
                new FormGeometry.Placement(ax, ay, artwork.width, artwork.height),
                row.theme);
          var leading = artwork.content.leading();
          if (leading != null && artwork.leadingWidth > 0)
            drawArtwork(
                graphics,
                leading,
                new FormGeometry.Placement(ax, ay, artwork.leadingWidth, artwork.leadingHeight),
                row.theme);
        }
        if (navigation && !row.heading && row.controls.size() == 1)
          drawWidget(graphics, row.controls.getFirst(), mx, my);
        else {
          var theme = row.theme;
          int color =
              row.anchor != null && row.anchor.equals(highlighted)
                  ? theme.color(ClientTheme.TextRole.ACTIVE)
                  : theme.color(row.labelRole);
          var lines = client.font.split(row.label, at.textWidth);
          for (int line = 0; line < lines.size(); line++)
            graphics.drawArgb(
                client.font,
                lines.get(line),
                left + border + at.x,
                y + at.textY + line * client.font.lineHeight,
                color,
                true);
          if (row.summaryDisclosure.allowed() && !row.summary.getString().isEmpty())
            theme.wrap(
                graphics,
                client.font,
                ClientTheme.TextRole.SUPPORT,
                row.summary,
                left + border + at.x,
                y + at.textY + at.summaryY,
                at.textWidth);
          if (row.summaryDisclosure.allowed())
            for (var widget : entryFactWidgets.getOrDefault(row.key, List.of()))
              if (allowed(widget)
                  && widget.getY() + widget.getHeight() > top
                  && widget.getY() < bottom) drawWidget(graphics, widget, mx, my);
          for (var widget : row.controls)
            if (allowed(widget)
                && widget.getY() + widget.getHeight() > top
                && widget.getY() < bottom) drawWidget(graphics, widget, mx, my);
        }

      } finally {
        endPaintClip(graphics, at);
      }
    }
  }

  private boolean beginPaintClip(FormCanvas canvas, Object key, int relativeY) {
    var state = paintClips.get(key);
    if (state == null) return true;
    if (!state.disclosure().allowed() || state.bounds().isEmpty()) return false;
    var bounds = state.bounds().orElseThrow();
    int x = Math.addExact(Math.addExact(left, border), bounds.x());
    int y = Math.addExact(relativeY, bounds.y());
    canvas.enableScissor(x, y, Math.addExact(x, bounds.width()), Math.addExact(y, bounds.height()));
    return true;
  }

  private void endPaintClip(FormCanvas canvas, Object key) {
    if (paintClips.containsKey(key)) canvas.disableScissor();
  }

  private void drawWidget(FormCanvas canvas, AbstractWidget widget, int x, int y) {
    if (!allowed(widget)) return;
    if (widgetClips.containsKey(widget) && !pointerAllowed(widget, x, y)) {
      // Supply a point outside this original control, rather than letting a clipped-away portion
      // acquire native hover/tooltip state. Native gesture capture retains its actual event data.
      x = widget.getX() == Integer.MIN_VALUE ? Integer.MAX_VALUE : widget.getX() - 1;
      y = widget.getY() == Integer.MIN_VALUE ? Integer.MAX_VALUE : widget.getY() - 1;
    }
    canvas.widget(widget, x, y, 0);
  }

  private void drawArtwork(
      FormCanvas canvas,
      ClientEntryGraphic graphic,
      FormGeometry.Placement bounds,
      ClientTheme theme) {
    canvas.enableScissor(
        bounds.x(), bounds.y(), bounds.x() + bounds.width(), bounds.y() + bounds.height());
    try {
      graphic.render(canvas, client.font, bounds, theme);
    } finally {
      canvas.disableScissor();
    }
  }

  @Override
  public List<? extends GuiEventListener> children() {
    return positions.stream().map(Positioned::widget).filter(this::allowed).toList();
  }

  @Override
  public GuiEventListener getFocused() {
    var focused = super.getFocused();
    if (focused instanceof AbstractWidget widget && !allowed(widget)) {
      for (var at : positions) if (at.widget == widget) rememberedFocus = at.key;
      restorePending = true;
      widget.setFocused(false);
      setDragging(false);
      super.setFocused((GuiEventListener) null);
      return null;
    }
    if (focused instanceof AbstractWidget widget
        && clearClippedChildFocus(widget, widgetClips.get(widget))) setDragging(false);
    return focused;
  }

  @Override
  public boolean mouseClicked(double x, double y, int button) {
    if (!isMouseOver(x, y) || extent <= height - border && x >= right - 8) return false;
    position();
    return super.mouseClicked(x, y, button);
  }

  @Override
  public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
    if (!scrollbarDragging()
        && getFocused() != null
        && isDragging()
        && button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT
        && dragFocused(x, y, button, dx, dy)) return true;
    boolean handled = super.mouseDragged(x, y, button, dx, dy);
    if (handled) position();
    return handled;
  }

  @Override
  public boolean mouseScrolled(double x, double y, double dx, double dy) {
    if (!isMouseOver(x, y)) return false;
    boolean result = super.mouseScrolled(x, y, dx, dy);
    position();
    return result;
  }

  @Override
  public void setFocused(GuiEventListener listener) {
    focus(listener, true);
  }

  private void focus(GuiEventListener listener, boolean reveal) {
    if (listener instanceof AbstractWidget widget && !allowed(widget)) return;
    super.setFocused(listener);
    if (listener != null && getFocused() == listener) {
      rememberedFocus = focusKey();
      restorePending = false;
    }
    if (reveal && listener instanceof AbstractWidget widget) {
      if (widget.getY() < top + border) scrollDistance -= top + border - widget.getY();
      else if (widget.getY() + widget.getHeight() > bottom - border)
        scrollDistance += widget.getY() + widget.getHeight() - bottom + border;
      scrollDistance = Math.clamp(scrollDistance, 0, Math.max(0, extent - height + border));
      position();
    }
  }

  @Override
  public void setFocused(boolean focused) {
    if (!focused) {
      restorePending = false;
      var current = focusKey();
      if (current != null) rememberedFocus = current;
      if (getFocused() != null) getFocused().setFocused(false);
      super.setFocused((GuiEventListener) null);
    }
  }

  @Override
  public ComponentPath nextFocusPath(
      net.minecraft.client.gui.navigation.FocusNavigationEvent event) {
    position();
    return widgetClips.isEmpty()
        ? super.nextFocusPath(event)
        : NativeClipFocus.next(this, event, target -> clippedFocus(target, event));
  }

  @Override
  public NarrationPriority narrationPriority() {
    return getFocused() == null ? NarrationPriority.NONE : NarrationPriority.FOCUSED;
  }

  private java.util.function.Supplier<UiReadingContent> readingContent =
      () -> UiReadingContent.EMPTY;

  void readingContent(UiReadingContent value) {
    readingContent(() -> value);
  }

  void readingContent(java.util.function.Supplier<UiReadingContent> value) {
    readingContent = java.util.Objects.requireNonNull(value);
  }

  @Override
  public void updateNarration(NarrationElementOutput output) {
    if (getFocused() instanceof AbstractWidget widget) {
      // Keep native value, usage and error narration at its own depth.
      widget.updateNarration(output.nest());
      if (widget instanceof EntryFactWidget) return;
      var row =
          rows.stream()
              .filter(candidate -> candidate.controls.contains(widget))
              .findFirst()
              .orElse(null);
      if (row != null) {
        // Controlled text supplies this exact guarded help in its own native narration.
        // Keep panel-only metadata, but do not repeat the child's help at another depth.
        boolean childOwnsHelp = widget instanceof ControlledTextInput;
        Component help =
            childOwnsHelp
                ? Component.empty()
                : controlHelp.getOrDefault(
                    widget, row.summaryDisclosure.allowed() ? row.summary : Component.empty());
        if (!childOwnsHelp && help.getString().isEmpty() && row.key != null) {
          // Collection controls inherit the authored field description, not a neighboring row.
          var parent =
              rows.stream()
                  .filter(
                      candidate ->
                          candidate.key != null
                              && row.key.startsWith(candidate.key + "/")
                              && candidate.disclosure.allowed()
                              && candidate.summaryDisclosure.allowed()
                              && !candidate.summary.getString().isEmpty())
                  .max(java.util.Comparator.comparingInt(candidate -> candidate.key.length()))
                  .orElse(null);
          if (parent != null) help = parent.summary;
        }
        if (row.summaryDisclosure.allowed()) {
          var metadata = entryFactsCaption(row.key);
          if (!metadata.getString().isEmpty())
            help =
                help.getString().isEmpty() ? metadata : help.copy().append("\n").append(metadata);
        }
        if (!help.getString().isEmpty()) output.add(NarratedElementType.HINT, help);
      }
    } else {
      var current = readingContent.get();
      output.add(
          NarratedElementType.TITLE,
          current.entries().isEmpty()
              ? Component.translatableWithFallback("reform.settings.title", "Settings")
              : current.narrationMessage());
    }
  }
}
