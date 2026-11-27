package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.presentation.FormLayout;
import design.inherent.reform.presentation.FormPresentation;
import design.inherent.reform.presentation.FormTarget;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class NativeControlCompositionTest {
  private static final FieldPath PATH = FieldPath.ROOT.field("distance");

  @Test
  void explicitCombinedContributionIsLazyAndKeepsSeparateDeclarationRefusals() {
    var calls = new AtomicInteger();
    ClientControlAdapter adapter =
        binding -> {
          calls.incrementAndGet();
          throw new AssertionError("Declaration entered a native factory");
        };
    ClientFieldComponent content =
        (scope, parts) -> {
          calls.incrementAndGet();
          throw new AssertionError("Declaration entered a component factory");
        };
    var combined = ClientFieldComponent.withNativeControl(adapter, content);
    var options =
        new ClientFormOptions<Object>(FormPresentation.EMPTY, Map.of())
            .withComponent(PATH, combined);
    assertSame(combined, options.components().get(PATH));
    assertTrue(options.controls().isEmpty());
    assertThrows(IllegalArgumentException.class, () -> options.withControl(PATH, adapter));
    assertThrows(
        IllegalArgumentException.class,
        () -> ClientFieldComponent.withNativeControl(adapter, combined));
    assertEquals(0, calls.get());
  }

  @Test
  void separateAdapterAndFieldComponentRefuseBeforeEitherFactoryInBothOrders() {
    var calls = new AtomicInteger();
    ClientControlAdapter adapter =
        binding -> {
          calls.incrementAndGet();
          throw new AssertionError("Refused declaration entered a native factory");
        };
    ClientFieldComponent component =
        (scope, parts) -> {
          calls.incrementAndGet();
          throw new AssertionError("Refused declaration entered a component factory");
        };
    var options = new ClientFormOptions<Object>(FormPresentation.EMPTY, Map.of());
    assertThrows(
        IllegalArgumentException.class,
        () -> options.withControl(PATH, adapter).withComponent(PATH, component));
    assertThrows(
        IllegalArgumentException.class,
        () -> options.withComponent(PATH, component).withControl(PATH, adapter));
    assertEquals(0, calls.get());
  }

  @Test
  void separateAdapterAndSectionComponentRefuseBeforeFactoriesInBothOrders() {
    var calls = new AtomicInteger();
    ClientControlAdapter adapter =
        binding -> {
          calls.incrementAndGet();
          throw new AssertionError("Refused declaration entered a native factory");
        };
    ClientSectionComponent<Object> component =
        (scope, parts) -> {
          calls.incrementAndGet();
          throw new AssertionError("Refused declaration entered a section factory");
        };
    var layout =
        new FormLayout(
            List.of(),
            List.of(new FormLayout.Group("adapted", "test.adapted", "Adapted", "", List.of(PATH))));
    var options =
        new ClientFormOptions<Object>(FormPresentation.EMPTY.withLayout(layout), Map.of());
    var section = new FormTarget.Section("group:adapted");
    assertThrows(
        IllegalArgumentException.class,
        () -> options.withControl(PATH, adapter).withSection(section, component));
    assertThrows(
        IllegalArgumentException.class,
        () -> options.withSection(section, component).withControl(PATH, adapter));
    assertEquals(0, calls.get());
  }
}
