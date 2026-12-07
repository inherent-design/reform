package design.inherent.reform.presentation.graphics;

import design.inherent.reform.owner.PolicyRefusal;

/** Finite geometry extent, declared before native buffer allocation. */
public record GraphicGeometryCapacity(int vertices, int triangles, long geometryBytes) {
  public GraphicGeometryCapacity {
    if (vertices < 0 || triangles < 0 || geometryBytes < 0)
      throw new IllegalArgumentException("Geometry capacity must be nonnegative and finite");
  }

  public long nativeVertexBytes() {
    return Math.max(1, (long) triangles * 3 * GraphicProjection.VERTEX_BYTES);
  }

  public void require(GraphicMesh mesh) {
    if (mesh.vertices().size() > vertices
        || mesh.triangles().size() > triangles
        || mesh.geometryBytes() > geometryBytes)
      throw new PolicyRefusal(
          "preview.frame_capacity", "The frame exceeds its prepared geometry capacity");
  }
}
