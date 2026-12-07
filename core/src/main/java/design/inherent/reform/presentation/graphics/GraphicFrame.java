package design.inherent.reform.presentation.graphics;

import java.util.Objects;

/**
 * Immutable local-space pose at one exact preparation identity. Revision zero is the initial pose.
 */
public record GraphicFrame(GraphicSourceStamp stamp, long revision, GraphicMesh mesh) {
  public GraphicFrame {
    Objects.requireNonNull(stamp);
    Objects.requireNonNull(mesh);
    if (revision < 0) throw new IllegalArgumentException("Frame revision must be nonnegative");
  }
}
