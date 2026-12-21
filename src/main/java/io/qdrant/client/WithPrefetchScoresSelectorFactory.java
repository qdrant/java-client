package io.qdrant.client;

import io.qdrant.client.grpc.Points.WithPrefetchScoresSelector;

/** Convenience methods for constructing {@link WithPrefetchScoresSelector} */
public final class WithPrefetchScoresSelectorFactory {
  private WithPrefetchScoresSelectorFactory() {}

  /**
   * Whether to include the result of each point in every prefetch of the request.
   *
   * @param enable if <code>true</code>, to include prefetch results, if <code>false</code>, none.
   * @return a new instance of {@link WithPrefetchScoresSelector}
   */
  public static WithPrefetchScoresSelector enable(boolean enable) {
    return WithPrefetchScoresSelector.newBuilder().setEnable(enable).build();
  }
}
