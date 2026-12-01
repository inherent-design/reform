package design.inherent.reform.authoring;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import design.inherent.reform.authoring.TimeCurve.Interpolation;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.validation.DecodedValue;
import design.inherent.reform.validation.Issue;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueShape;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ParameterTest {
  @Test
  void exactNativeIdentitiesAndOriginalTypeRemainDistinct() {
    var type = ValueTypes.decimal(0, 100);
    var amount = new Parameter<>("amount", type, 0.0, Set.of(Interpolation.LINEAR));
    var keyframe =
        new Parameter<>("SKYWEAVE_SHADER_V1_AMOUNT", type, 0.0, Set.of(Interpolation.LINEAR));
    assertEquals("amount", amount.id());
    assertEquals("SKYWEAVE_SHADER_V1_AMOUNT", keyframe.id());
    assertSame(type, amount.type());
    assertSame(type.shape(), amount.type().shape());
    assertNotEquals(amount.id(), keyframe.id());
    assertNotEquals(amount, new Parameter<>("amount", type, 0.0, Set.of(Interpolation.LINEAR)));
  }

  @Test
  void discreteDoubleDefaultUsesCompleteCodecRatherThanIntervalMetadata() {
    var base = ValueTypes.decimal(0, 5);
    var codec =
        base.codec()
            .validate(
                value ->
                    value == Math.rint(value) && value != 3
                        ? DataResult.success(value)
                        : DataResult.error(() -> "Expected an admitted integral style"));
    var style = ValueType.of(codec, base.shape(), base.snapshotPolicy());
    var parameter = new Parameter<>("style", style, 5.0, Set.of(Interpolation.STEP));
    assertEquals(5.0, parameter.defaultValue());
    assertEquals(Set.of(Interpolation.STEP), parameter.interpolation());
    for (double invalid : new double[] {-1, 3, 2.5, 6, Double.NaN}) {
      assertThrows(
          IllegalArgumentException.class,
          () -> new Parameter<>("style", style, invalid, Set.of(Interpolation.STEP)));
    }
  }

  @Test
  void mutableDefaultIsOwnedOnInputAndEveryRead() {
    ValueType<List<Integer>> type =
        ValueType.of(
            Codec.INT.listOf(),
            ValueTypes.list(ValueTypes.integer(0, 10), 3).shape(),
            (value, context) -> new ArrayList<>(value));
    var input = new ArrayList<>(List.of(1, 2));
    var parameter = new Parameter<>("example:weights", type, input, Set.of());
    input.set(0, 9);
    parameter.defaultValue().clear();
    assertEquals(List.of(1, 2), parameter.defaultValue());
  }

  @Test
  void partialAndLossyCodecDefaultsRefuse() {
    var shape = ValueTypes.integer(0, 10).shape();
    var partial =
        ValueType.of(
            Codec.INT.validate(value -> DataResult.error(() -> "Partial value", value)),
            shape,
            SnapshotPolicy.<Integer>immutable());
    assertThrows(
        IllegalArgumentException.class,
        () -> new Parameter<>("example:partial", partial, 2, Set.of()));
    var lossy =
        ValueType.of(
            Codec.INT.xmap(value -> value + 1, value -> value),
            shape,
            SnapshotPolicy.<Integer>immutable());
    assertThrows(
        IllegalArgumentException.class, () -> new Parameter<>("example:lossy", lossy, 2, Set.of()));
  }

  @Test
  void originalDecodeValidationIsRetained() {
    var base = ValueTypes.integer(0, 10);
    var type =
        new ValueType<Integer>() {
          public Codec<Integer> codec() {
            return base.codec();
          }

          public ValueShape shape() {
            return base.shape();
          }

          public SnapshotPolicy<Integer> snapshotPolicy() {
            return base.snapshotPolicy();
          }

          @Override
          public <O> DecodedValue<Integer> decode(DynamicOps<O> ops, O input, FieldPath path) {
            return DecodedValue.failure(Issue.error("example.unavailable", path, "Unavailable"));
          }
        };
    assertThrows(
        IllegalArgumentException.class,
        () -> new Parameter<>("example:unavailable", type, 2, Set.of()));
  }

  @Test
  void capabilityDeclarationIsImmutableAndNeverInferredFromType() {
    var modes = new HashSet<>(Set.of(Interpolation.STEP));
    var parameter = new Parameter<>("example:count", ValueTypes.integer(0, 10), 2, modes);
    modes.add(Interpolation.LINEAR);
    assertEquals(Set.of(Interpolation.STEP), parameter.interpolation());
    assertThrows(
        UnsupportedOperationException.class,
        () -> parameter.interpolation().add(Interpolation.LOG));
    assertTrue(
        new Parameter<>("example:manual", ValueTypes.bool(), false, Set.of())
            .interpolation()
            .isEmpty());
  }

  @Test
  void invalidIdentityAndMissingContractRefuseWithoutNormalization() {
    for (String id : new String[] {"", " leading", "trailing ", "a\nb", "a".repeat(256)}) {
      assertThrows(
          IllegalArgumentException.class,
          () -> new Parameter<>(id, ValueTypes.bool(), false, Set.of()));
    }
    assertEquals(
        "A".repeat(255), new Parameter<>("A".repeat(255), ValueTypes.bool(), false, Set.of()).id());
    assertThrows(
        NullPointerException.class,
        () -> new Parameter<>("example:null", ValueTypes.bool(), null, Set.of()));
  }
}
