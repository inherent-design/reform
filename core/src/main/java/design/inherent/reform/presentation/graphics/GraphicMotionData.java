package design.inherent.reform.presentation.graphics;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.owner.PolicyRefusal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Frozen resources and initial pose. Evaluation, time, native leases, and callbacks stay outside.
 */
public record GraphicMotionData(
    GraphicSourceStamp stamp,
    GraphicMesh initialMesh,
    Map<DocumentId, GraphicMaterial> materials,
    Map<DocumentId, GraphicPixels> textures,
    GraphicGeometryCapacity capacity,
    GraphicCamera camera,
    List<GraphicSceneData.Fact> facts) {
  public GraphicMotionData {
    Objects.requireNonNull(stamp);
    Objects.requireNonNull(initialMesh);
    materials = Map.copyOf(materials);
    textures = Map.copyOf(textures);
    Objects.requireNonNull(capacity);
    Objects.requireNonNull(camera);
    facts = GraphicSceneData.freezeFacts(facts);
    capacity.require(initialMesh);
    if (!materials.keySet().containsAll(initialMesh.materials()))
      throw new IllegalArgumentException("Initial pose references an undeclared material");
    for (var material : materials.values())
      if (!textures.containsKey(material.texture()))
        throw new IllegalArgumentException("Every declared material needs its captured texture");
    textures.forEach(
        (id, pixels) -> {
          if (!id.equals(pixels.id()))
            throw new IllegalArgumentException("Texture identity mismatch");
        });
  }

  /** Keep fixed GraphicScene's exact used-material invariant, without copying pixel arrays. */
  public GraphicScene scene(GraphicMesh mesh) {
    capacity.require(mesh);
    if (!materials.keySet().containsAll(mesh.materials()))
      throw new PolicyRefusal(
          "preview.frame_material", "The frame references an unprepared material");
    return new GraphicScene(
        mesh,
        mesh.materials().stream().collect(Collectors.toUnmodifiableMap(id -> id, materials::get)),
        textures);
  }

  public void requireBudget(GraphicLimits limits) {
    scene(initialMesh).requireBudget(limits);
    if (outputBytes() > limits.outputBytes()
        || capacity.geometryBytes() > limits.outputBytes()
        || capacity.nativeVertexBytes() > limits.nativeBytes()
        || (long) materials.size() + textures.size() > limits.resources())
      throw new PolicyRefusal(
          "preview.budget", "Prepared motion exceeds its declared output or native allowance");
  }

  public long outputBytes() {
    long bytes = Math.addExact(initialMesh.geometryBytes(), GraphicSceneData.factBytes(facts));
    for (var texture : textures.values()) bytes = Math.addExact(bytes, texture.bytes());
    for (var entry : materials.entrySet())
      bytes =
          Math.addExact(
              bytes,
              64L
                  + 2L * entry.getKey().toString().length()
                  + 2L * entry.getValue().texture().toString().length());
    return bytes;
  }
}
