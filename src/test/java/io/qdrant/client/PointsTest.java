package io.qdrant.client;

import static io.qdrant.client.ConditionFactory.hasId;
import static io.qdrant.client.ConditionFactory.matchKeyword;
import static io.qdrant.client.ConditionFactory.matchSubstring;
import static io.qdrant.client.ConditionFactory.matchText;
import static io.qdrant.client.ExpressionFactory.acosh;
import static io.qdrant.client.ExpressionFactory.constant;
import static io.qdrant.client.ExpressionFactory.max;
import static io.qdrant.client.ExpressionFactory.min;
import static io.qdrant.client.ExpressionFactory.sum;
import static io.qdrant.client.ExpressionFactory.variable;
import static io.qdrant.client.PointIdFactory.id;
import static io.qdrant.client.QueryFactory.dbsf;
import static io.qdrant.client.QueryFactory.formula;
import static io.qdrant.client.QueryFactory.fusion;
import static io.qdrant.client.QueryFactory.nearest;
import static io.qdrant.client.QueryFactory.orderBy;
import static io.qdrant.client.QueryFactory.sample;
import static io.qdrant.client.QueryFactory.text;
import static io.qdrant.client.TargetVectorFactory.targetVector;
import static io.qdrant.client.ValueFactory.value;
import static io.qdrant.client.VectorFactory.vector;
import static io.qdrant.client.VectorInputFactory.vectorInput;
import static io.qdrant.client.VectorsFactory.namedVectors;
import static io.qdrant.client.VectorsFactory.vectors;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.grpc.Grpc;
import io.grpc.InsecureChannelCredentials;
import io.grpc.ManagedChannel;
import io.qdrant.client.grpc.Collections;
import io.qdrant.client.grpc.Collections.CollectionInfo;
import io.qdrant.client.grpc.Collections.CreateCollection;
import io.qdrant.client.grpc.Collections.Distance;
import io.qdrant.client.grpc.Collections.FloatIndexParams;
import io.qdrant.client.grpc.Collections.PayloadIndexParams;
import io.qdrant.client.grpc.Collections.PayloadSchemaType;
import io.qdrant.client.grpc.Collections.SparseVectorConfig;
import io.qdrant.client.grpc.Collections.SparseVectorParams;
import io.qdrant.client.grpc.Collections.TextIndexParams;
import io.qdrant.client.grpc.Collections.TextScoringParams;
import io.qdrant.client.grpc.Collections.TextScoringType;
import io.qdrant.client.grpc.Collections.TokenizerType;
import io.qdrant.client.grpc.Collections.VectorParams;
import io.qdrant.client.grpc.Collections.VectorsConfig;
import io.qdrant.client.grpc.Common.Filter;
import io.qdrant.client.grpc.Points;
import io.qdrant.client.grpc.Points.BatchErrorMode;
import io.qdrant.client.grpc.Points.BatchResult;
import io.qdrant.client.grpc.Points.Bm25Params;
import io.qdrant.client.grpc.Points.Dbsf;
import io.qdrant.client.grpc.Points.DiscoverPoints;
import io.qdrant.client.grpc.Points.Expression;
import io.qdrant.client.grpc.Points.Formula;
import io.qdrant.client.grpc.Points.Fusion;
import io.qdrant.client.grpc.Points.MaxExpression;
import io.qdrant.client.grpc.Points.MinExpression;
import io.qdrant.client.grpc.Points.PointGroup;
import io.qdrant.client.grpc.Points.PointStruct;
import io.qdrant.client.grpc.Points.PointVectors;
import io.qdrant.client.grpc.Points.PointsIdsList;
import io.qdrant.client.grpc.Points.PointsSelector;
import io.qdrant.client.grpc.Points.PointsUpdateOperation;
import io.qdrant.client.grpc.Points.PointsUpdateOperation.ClearPayload;
import io.qdrant.client.grpc.Points.PointsUpdateOperation.UpdateVectors;
import io.qdrant.client.grpc.Points.PrefetchQuery;
import io.qdrant.client.grpc.Points.PrefetchResult;
import io.qdrant.client.grpc.Points.QueryBatchErrorCode;
import io.qdrant.client.grpc.Points.QueryBatchPoints;
import io.qdrant.client.grpc.Points.QueryPointGroups;
import io.qdrant.client.grpc.Points.QueryPoints;
import io.qdrant.client.grpc.Points.RecommendInput;
import io.qdrant.client.grpc.Points.RecommendPointGroups;
import io.qdrant.client.grpc.Points.RecommendPoints;
import io.qdrant.client.grpc.Points.RetrievedPoint;
import io.qdrant.client.grpc.Points.Sample;
import io.qdrant.client.grpc.Points.ScoredPoint;
import io.qdrant.client.grpc.Points.ScrollPoints;
import io.qdrant.client.grpc.Points.ScrollResponse;
import io.qdrant.client.grpc.Points.SearchParams;
import io.qdrant.client.grpc.Points.SearchPointGroups;
import io.qdrant.client.grpc.Points.SearchPoints;
import io.qdrant.client.grpc.Points.SumExpression;
import io.qdrant.client.grpc.Points.TextQuery;
import io.qdrant.client.grpc.Points.UpdateResult;
import io.qdrant.client.grpc.Points.UpdateStatus;
import io.qdrant.client.grpc.Points.VectorsOutput;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.qdrant.QdrantContainer;
import org.testcontainers.shaded.com.google.common.collect.ImmutableList;
import org.testcontainers.shaded.com.google.common.collect.ImmutableMap;
import org.testcontainers.shaded.com.google.common.collect.ImmutableSet;

@Testcontainers
class PointsTest {
  @Container
  private static final QdrantContainer QDRANT_CONTAINER =
      new QdrantContainer(DockerImage.QDRANT_IMAGE);

  private QdrantClient client;
  private ManagedChannel channel;
  private String testName;

  @BeforeEach
  public void setup(TestInfo testInfo) {
    testName = testInfo.getDisplayName().replace("()", "");
    channel =
        Grpc.newChannelBuilder(
                QDRANT_CONTAINER.getGrpcHostAddress(), InsecureChannelCredentials.create())
            .build();
    QdrantGrpcClient grpcClient = QdrantGrpcClient.newBuilder(channel).build();
    client = new QdrantClient(grpcClient);
  }

  @AfterEach
  public void teardown() throws Exception {
    List<String> collectionNames = client.listCollectionsAsync().get();
    for (String collectionName : collectionNames) {
      client.deleteCollectionAsync(collectionName).get();
    }
    client.close();
    channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
  }

  @Test
  public void retrieve() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<RetrievedPoint> points = client.retrieveAsync(testName, id(9), null).get();

    assertEquals(1, points.size());
    RetrievedPoint point = points.get(0);
    assertEquals(id(9), point.getId());
    assertEquals(ImmutableSet.of("foo", "bar", "date"), point.getPayloadMap().keySet());
    assertEquals(value("goodbye"), point.getPayloadMap().get("foo"));
    assertEquals(value(2), point.getPayloadMap().get("bar"));
    assertEquals(VectorsOutput.getDefaultInstance(), point.getVectors());
  }

  @Test
  public void retrieve_with_vector_without_payload()
      throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<RetrievedPoint> points = client.retrieveAsync(testName, id(8), false, true, null).get();

    assertEquals(1, points.size());
    RetrievedPoint point = points.get(0);
    assertEquals(id(8), point.getId());
    assertTrue(point.getPayloadMap().isEmpty());
    assertEquals(
        VectorsOutput.VectorsOptionsCase.VECTOR, point.getVectors().getVectorsOptionsCase());
  }

  @Test
  public void setPayload() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    client
        .setPayloadAsync(
            testName, ImmutableMap.of("bar", value("some bar")), id(9), null, null, null)
        .get();

    List<RetrievedPoint> points = client.retrieveAsync(testName, id(9), null).get();

    assertEquals(1, points.size());
    RetrievedPoint point = points.get(0);
    assertEquals(id(9), point.getId());
    assertEquals(ImmutableSet.of("foo", "bar", "date"), point.getPayloadMap().keySet());
    assertEquals(value("some bar"), point.getPayloadMap().get("bar"));
    assertEquals(value("goodbye"), point.getPayloadMap().get("foo"));
  }

  @Test
  public void overwritePayload() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    client
        .overwritePayloadAsync(
            testName, ImmutableMap.of("bar", value("some bar")), id(9), null, null, null)
        .get();

    List<RetrievedPoint> points = client.retrieveAsync(testName, id(9), null).get();

    assertEquals(1, points.size());
    RetrievedPoint point = points.get(0);
    assertEquals(id(9), point.getId());
    assertEquals(ImmutableSet.of("bar"), point.getPayloadMap().keySet());
    assertEquals(value("some bar"), point.getPayloadMap().get("bar"));
  }

  @Test
  public void deletePayload() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    client
        .setPayloadAsync(
            testName, ImmutableMap.of("bar", value("some bar")), id(9), null, null, null)
        .get();

    client.deletePayloadAsync(testName, ImmutableList.of("foo"), id(9), null, null, null).get();

    List<RetrievedPoint> points = client.retrieveAsync(testName, id(9), null).get();

    assertEquals(1, points.size());
    RetrievedPoint point = points.get(0);
    assertEquals(id(9), point.getId());
    assertEquals(ImmutableSet.of("bar", "date"), point.getPayloadMap().keySet());
    assertEquals(value("some bar"), point.getPayloadMap().get("bar"));
  }

  @Test
  public void clearPayload() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    client.clearPayloadAsync(testName, id(9), true, null, null).get();

    List<RetrievedPoint> points = client.retrieveAsync(testName, id(9), null).get();

    assertEquals(1, points.size());
    RetrievedPoint point = points.get(0);
    assertEquals(id(9), point.getId());
    assertTrue(point.getPayloadMap().isEmpty());
  }

  @Test
  public void createFieldIndex() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    UpdateResult result =
        client
            .createPayloadIndexAsync(
                testName, "foo", PayloadSchemaType.Keyword, null, null, null, null)
            .get();

    assertEquals(UpdateStatus.Completed, result.getStatus());

    result =
        client
            .createPayloadIndexAsync(
                testName, "bar", PayloadSchemaType.Integer, null, null, null, null)
            .get();

    assertEquals(UpdateStatus.Completed, result.getStatus());

    CollectionInfo collectionInfo = client.getCollectionInfoAsync(testName).get();
    assertEquals(ImmutableSet.of("foo", "bar"), collectionInfo.getPayloadSchemaMap().keySet());
    assertEquals(
        PayloadSchemaType.Keyword, collectionInfo.getPayloadSchemaMap().get("foo").getDataType());
    assertEquals(
        PayloadSchemaType.Integer, collectionInfo.getPayloadSchemaMap().get("bar").getDataType());
  }

  @Test
  public void createDatetimeFieldIndex() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    UpdateResult result =
        client
            .createPayloadIndexAsync(
                testName, "date", PayloadSchemaType.Datetime, null, null, null, null)
            .get();

    assertEquals(UpdateStatus.Completed, result.getStatus());

    CollectionInfo collectionInfo = client.getCollectionInfoAsync(testName).get();
    assertEquals(ImmutableSet.of("date"), collectionInfo.getPayloadSchemaMap().keySet());
    assertEquals(
        PayloadSchemaType.Datetime, collectionInfo.getPayloadSchemaMap().get("date").getDataType());
  }

  @Test
  public void deleteFieldIndex() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    UpdateResult result =
        client
            .createPayloadIndexAsync(
                testName, "foo", PayloadSchemaType.Keyword, null, null, null, null)
            .get();
    assertEquals(UpdateStatus.Completed, result.getStatus());

    result = client.deletePayloadIndexAsync(testName, "foo", null, null, null).get();
    assertEquals(UpdateStatus.Completed, result.getStatus());
  }

  @Test
  public void search() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<ScoredPoint> points =
        client
            .searchAsync(
                SearchPoints.newBuilder()
                    .setCollectionName(testName)
                    .setWithPayload(WithPayloadSelectorFactory.enable(true))
                    .addAllVector(ImmutableList.of(10.4f, 11.4f))
                    .setLimit(1)
                    .build())
            .get();

    assertEquals(1, points.size());
    ScoredPoint point = points.get(0);
    assertEquals(id(9), point.getId());
    assertEquals(ImmutableSet.of("foo", "bar", "date"), point.getPayloadMap().keySet());
    assertEquals(value("goodbye"), point.getPayloadMap().get("foo"));
    assertEquals(value(2), point.getPayloadMap().get("bar"));
    assertFalse(point.getVectors().hasVector());
  }

  @Test
  public void searchBatch() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<BatchResult> batchResults =
        client
            .searchBatchAsync(
                testName,
                ImmutableList.of(
                    SearchPoints.newBuilder()
                        .addAllVector(ImmutableList.of(10.4f, 11.4f))
                        .setLimit(1)
                        .build(),
                    SearchPoints.newBuilder()
                        .addAllVector(ImmutableList.of(3.4f, 4.4f))
                        .setLimit(1)
                        .build()),
                null)
            .get();

    assertEquals(2, batchResults.size());
    BatchResult result = batchResults.get(0);
    assertEquals(1, result.getResultCount());
    assertEquals(id(9), result.getResult(0).getId());
    result = batchResults.get(1);
    assertEquals(1, result.getResultCount());
    assertEquals(id(8), result.getResult(0).getId());
  }

  @Test
  public void searchGroups() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    client
        .upsertAsync(
            testName,
            ImmutableList.of(
                PointStruct.newBuilder()
                    .setId(id(10))
                    .setVectors(VectorsFactory.vectors(30f, 31f))
                    .putAllPayload(ImmutableMap.of("foo", value("hello")))
                    .build()))
        .get();

    List<PointGroup> groups =
        client
            .searchGroupsAsync(
                SearchPointGroups.newBuilder()
                    .setCollectionName(testName)
                    .addAllVector(ImmutableList.of(10.4f, 11.4f))
                    .setGroupBy("foo")
                    .setGroupSize(2)
                    .setLimit(10)
                    .build())
            .get();

    assertEquals(2, groups.size());
    assertEquals(1, groups.stream().filter(g -> g.getHitsCount() == 2).count());
    assertEquals(1, groups.stream().filter(g -> g.getHitsCount() == 1).count());
  }

  @Test
  public void scroll() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    ScrollResponse scrollResponse =
        client
            .scrollAsync(ScrollPoints.newBuilder().setCollectionName(testName).setLimit(1).build())
            .get();

    assertEquals(1, scrollResponse.getResultCount());
    assertTrue(scrollResponse.hasNextPageOffset());

    scrollResponse =
        client
            .scrollAsync(
                ScrollPoints.newBuilder()
                    .setCollectionName(testName)
                    .setLimit(1)
                    .setOffset(scrollResponse.getNextPageOffset())
                    .build())
            .get();

    assertEquals(1, scrollResponse.getResultCount());
    assertFalse(scrollResponse.hasNextPageOffset());
  }

  @Test
  public void scrollWithOrdering() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    Collections.PayloadIndexParams params =
        Collections.PayloadIndexParams.newBuilder()
            .setIntegerIndexParams(
                Collections.IntegerIndexParams.newBuilder().setLookup(false).setRange(true).build())
            .build();

    UpdateResult resultIndex =
        client
            .createPayloadIndexAsync(
                testName, "bar", PayloadSchemaType.Integer, params, true, null, null)
            .get();

    assertEquals(UpdateStatus.Completed, resultIndex.getStatus());

    CollectionInfo collectionInfo = client.getCollectionInfoAsync(testName).get();
    assertEquals(ImmutableSet.of("bar"), collectionInfo.getPayloadSchemaMap().keySet());

    ScrollResponse scrollResponse =
        client
            .scrollAsync(
                ScrollPoints.newBuilder()
                    .setCollectionName(testName)
                    .setLimit(1)
                    .setOrderBy(
                        Points.OrderBy.newBuilder()
                            .setDirection(Points.Direction.Desc)
                            .setKey("bar")
                            .build())
                    .build())
            .get();

    assertEquals(1, scrollResponse.getResultCount());
    assertFalse(scrollResponse.hasNextPageOffset());
    assertEquals(scrollResponse.getResult(0).getId(), id(9));
  }

  @Test
  public void recommend() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<ScoredPoint> points =
        client
            .recommendAsync(
                RecommendPoints.newBuilder()
                    .setCollectionName(testName)
                    .addPositive(id(8))
                    .setLimit(1)
                    .build())
            .get();

    assertEquals(1, points.size());
    assertEquals(id(9), points.get(0).getId());
  }

  @Test
  public void recommendBatch() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<BatchResult> batchResults =
        client
            .recommendBatchAsync(
                testName,
                ImmutableList.of(
                    RecommendPoints.newBuilder()
                        .setCollectionName(testName)
                        .addPositive(id(8))
                        .setLimit(1)
                        .build(),
                    RecommendPoints.newBuilder()
                        .setCollectionName(testName)
                        .addPositive(id(9))
                        .setLimit(1)
                        .build()),
                null)
            .get();

    assertEquals(2, batchResults.size());
    BatchResult result = batchResults.get(0);
    assertEquals(1, result.getResultCount());
    assertEquals(id(9), result.getResult(0).getId());
    result = batchResults.get(1);
    assertEquals(1, result.getResultCount());
    assertEquals(id(8), result.getResult(0).getId());
  }

  @Test
  public void recommendGroups() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    client
        .upsertAsync(
            testName,
            ImmutableList.of(
                PointStruct.newBuilder()
                    .setId(id(10))
                    .setVectors(VectorsFactory.vectors(30f, 31f))
                    .putAllPayload(ImmutableMap.of("foo", value("hello")))
                    .build()))
        .get();

    List<PointGroup> groups =
        client
            .recommendGroupsAsync(
                RecommendPointGroups.newBuilder()
                    .setCollectionName(testName)
                    .setGroupBy("foo")
                    .addPositive(id(9))
                    .setGroupSize(2)
                    .setLimit(10)
                    .build())
            .get();

    assertEquals(1, groups.size());
    assertEquals(2, groups.get(0).getHitsCount());
  }

  @Test
  public void discover() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<ScoredPoint> points =
        client
            .discoverAsync(
                DiscoverPoints.newBuilder()
                    .setCollectionName(testName)
                    .setTarget(targetVector(vector(ImmutableList.of(10.4f, 11.4f))))
                    .setLimit(1)
                    .build())
            .get();

    assertEquals(1, points.size());
    assertEquals(id(9), points.get(0).getId());
  }

  @Test
  public void discoverBatch() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<BatchResult> batchResults =
        client
            .discoverBatchAsync(
                testName,
                ImmutableList.of(
                    DiscoverPoints.newBuilder()
                        .setCollectionName(testName)
                        .setTarget(targetVector(vector(ImmutableList.of(10.4f, 11.4f))))
                        .setLimit(1)
                        .build(),
                    DiscoverPoints.newBuilder()
                        .setCollectionName(testName)
                        .setTarget(targetVector(vector(ImmutableList.of(3.5f, 4.5f))))
                        .setLimit(1)
                        .build()),
                null)
            .get();

    assertEquals(2, batchResults.size());
    BatchResult result = batchResults.get(0);
    assertEquals(1, result.getResultCount());
    assertEquals(id(9), result.getResult(0).getId());
    result = batchResults.get(1);
    assertEquals(1, result.getResultCount());
    assertEquals(id(8), result.getResult(0).getId());
  }

  @Test
  public void count() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);
    Long count = client.countAsync(testName).get();
    assertEquals(2, count);
  }

  @Test
  public void count_with_filter() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);
    Long count =
        client
            .countAsync(
                testName,
                Filter.newBuilder()
                    .addMust(hasId(id(9)))
                    .addMust(matchKeyword("foo", "goodbye"))
                    .build(),
                null)
            .get();
    assertEquals(1, count);
  }

  @Test
  public void delete_by_id() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<RetrievedPoint> points = client.retrieveAsync(testName, id(8), false, false, null).get();

    assertEquals(1, points.size());

    client.deleteAsync(testName, ImmutableList.of(id(8))).get();

    points = client.retrieveAsync(testName, id(8), false, false, null).get();

    assertEquals(0, points.size());
  }

  @Test
  public void delete_by_filter() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<RetrievedPoint> points = client.retrieveAsync(testName, id(8), false, false, null).get();

    assertEquals(1, points.size());

    client
        .deleteAsync(testName, Filter.newBuilder().addMust(matchKeyword("foo", "hello")).build())
        .get();

    points = client.retrieveAsync(testName, id(8), false, false, null).get();

    assertEquals(0, points.size());
  }

  @Test
  public void batchPointUpdate() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<PointsUpdateOperation> operations =
        Arrays.asList(
            PointsUpdateOperation.newBuilder()
                .setClearPayload(
                    ClearPayload.newBuilder()
                        .setPoints(
                            PointsSelector.newBuilder()
                                .setPoints(PointsIdsList.newBuilder().addIds(id(9))))
                        .build())
                .build(),
            PointsUpdateOperation.newBuilder()
                .setUpdateVectors(
                    UpdateVectors.newBuilder()
                        .addPoints(
                            PointVectors.newBuilder().setId(id(9)).setVectors(vectors(0.6f, 0.7f))))
                .build());

    List<UpdateResult> response = client.batchUpdateAsync(testName, operations).get();

    response.forEach(result -> assertEquals(UpdateStatus.Completed, result.getStatus()));
  }

  @Test
  public void query() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<ScoredPoint> points =
        client.queryAsync(QueryPoints.newBuilder().setCollectionName(testName).build()).get();

    assertEquals(2, points.size());
    assertEquals(points.get(0).getId(), id(8));
    assertEquals(points.get(1).getId(), id(9));

    points =
        client
            .queryAsync(QueryPoints.newBuilder().setCollectionName(testName).setLimit(1).build())
            .get();

    assertEquals(1, points.size());
    assertEquals(id(8), points.get(0).getId());
  }

  @Test
  public void queryWithFilter() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<ScoredPoint> points =
        client
            .queryAsync(
                QueryPoints.newBuilder()
                    .setCollectionName(testName)
                    .setFilter(Filter.newBuilder().addMust(matchKeyword("foo", "hello")).build())
                    .build())
            .get();

    assertEquals(1, points.size());
    assertEquals(id(8), points.get(0).getId());
  }

  @Test
  public void queryNearestWithID() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<ScoredPoint> points =
        client
            .queryAsync(
                QueryPoints.newBuilder().setCollectionName(testName).setQuery(nearest(8)).build())
            .get();

    assertEquals(1, points.size());
    assertEquals(id(9), points.get(0).getId());
  }

  @Test
  public void queryNearestWithVector() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<ScoredPoint> points =
        client
            .queryAsync(
                QueryPoints.newBuilder()
                    .setCollectionName(testName)
                    .setQuery(nearest(10.5f, 11.5f))
                    .build())
            .get();

    assertEquals(2, points.size());
    assertEquals(id(9), points.get(0).getId());
  }

  @Test
  public void queryOrderBy() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    Collections.PayloadIndexParams params =
        Collections.PayloadIndexParams.newBuilder()
            .setIntegerIndexParams(
                Collections.IntegerIndexParams.newBuilder().setLookup(false).setRange(true).build())
            .build();

    UpdateResult resultIndex =
        client
            .createPayloadIndexAsync(
                testName, "bar", PayloadSchemaType.Integer, params, true, null, null)
            .get();

    assertEquals(UpdateStatus.Completed, resultIndex.getStatus());

    CollectionInfo collectionInfo = client.getCollectionInfoAsync(testName).get();
    assertEquals(ImmutableSet.of("bar"), collectionInfo.getPayloadSchemaMap().keySet());
    assertEquals(
        PayloadSchemaType.Integer, collectionInfo.getPayloadSchemaMap().get("bar").getDataType());

    List<ScoredPoint> points =
        client
            .queryAsync(
                QueryPoints.newBuilder()
                    .setCollectionName(testName)
                    .setLimit(1)
                    .setQuery(orderBy("bar"))
                    .build())
            .get();

    assertEquals(1, points.size());
    assertEquals(id(8), points.get(0).getId());
  }

  @Test
  public void queryWithPrefetchLimit() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<ScoredPoint> points =
        client
            .queryAsync(
                QueryPoints.newBuilder()
                    .addPrefetch(PrefetchQuery.newBuilder().setLimit(1).build())
                    .setCollectionName(testName)
                    .setQuery(nearest(10.5f, 11.5f))
                    .build())
            .get();

    assertEquals(1, points.size());
  }

  @Test
  public void queryWithPrefetchAndFusion() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<ScoredPoint> points =
        client
            .queryAsync(
                QueryPoints.newBuilder()
                    .addPrefetch(PrefetchQuery.newBuilder().setQuery(nearest(10.5f, 11.5f)).build())
                    .addPrefetch(PrefetchQuery.newBuilder().setQuery(nearest(3.5f, 4.5f)).build())
                    .setCollectionName(testName)
                    .setQuery(fusion(Fusion.RRF))
                    .build())
            .get();

    assertEquals(2, points.size());
  }

  @Test
  public void queryWithPrefetchAndDbsf() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<ScoredPoint> points =
        client
            .queryAsync(
                QueryPoints.newBuilder()
                    .addPrefetch(PrefetchQuery.newBuilder().setQuery(nearest(10.5f, 11.5f)).build())
                    .addPrefetch(PrefetchQuery.newBuilder().setQuery(nearest(3.5f, 4.5f)).build())
                    .setCollectionName(testName)
                    .setQuery(dbsf(Dbsf.newBuilder().addWeights(1).addWeights(2).build()))
                    .build())
            .get();

    assertEquals(2, points.size());
  }

  @Test
  public void queryWithPrefetchScores() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<ScoredPoint> direct =
        client
            .queryAsync(
                QueryPoints.newBuilder()
                    .setCollectionName(testName)
                    .setQuery(nearest(10.5f, 11.5f))
                    .build())
            .get();

    List<ScoredPoint> points =
        client
            .queryAsync(
                QueryPoints.newBuilder()
                    .addPrefetch(PrefetchQuery.newBuilder().setQuery(nearest(10.5f, 11.5f)).build())
                    .setCollectionName(testName)
                    .setQuery(fusion(Fusion.RRF))
                    .setWithPrefetchScores(WithPrefetchScoresSelectorFactory.enable(true))
                    .build())
            .get();

    assertEquals(direct.size(), points.size());
    for (ScoredPoint point : points) {
      ScoredPoint expected =
          direct.stream().filter(p -> p.getId().equals(point.getId())).findFirst().get();
      assertEquals(1, point.getPrefetchCount());
      assertEquals(PrefetchResult.KindCase.SCORE, point.getPrefetch(0).getKindCase());
      // The prefetch score is the score before fusion, i.e. the plain query score.
      assertEquals(expected.getScore(), point.getPrefetch(0).getScore(), 1e-6);
    }

    List<ScoredPoint> disabled =
        client
            .queryAsync(
                QueryPoints.newBuilder()
                    .addPrefetch(PrefetchQuery.newBuilder().setQuery(nearest(10.5f, 11.5f)).build())
                    .setCollectionName(testName)
                    .setQuery(fusion(Fusion.RRF))
                    .setWithPrefetchScores(WithPrefetchScoresSelectorFactory.enable(false))
                    .build())
            .get();
    assertEquals(direct.size(), disabled.size());
    for (ScoredPoint point : disabled) {
      assertEquals(0, point.getPrefetchCount());
    }
  }

  @Test
  public void queryBatchOnErrorFailQuery() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    QueryBatchPoints.Builder request =
        QueryBatchPoints.newBuilder()
            .setCollectionName(testName)
            .addQueryPoints(
                QueryPoints.newBuilder()
                    .setCollectionName(testName)
                    .setQuery(nearest(10.5f, 11.5f))
                    .build())
            .addQueryPoints(
                QueryPoints.newBuilder()
                    .setCollectionName(testName)
                    .setQuery(
                        QueryFactory.recommend(
                            RecommendInput.newBuilder().addPositive(vectorInput(424242)).build()))
                    .build());

    // Default (FailBatch): one bad query fails the whole batch.
    assertThrows(ExecutionException.class, () -> client.queryBatchAsync(request.build()).get());

    List<BatchResult> results =
        client.queryBatchAsync(request.setOnError(BatchErrorMode.FailQuery).build()).get();

    assertEquals(2, results.size());
    assertFalse(results.get(0).hasError());
    assertEquals(2, results.get(0).getResultCount());
    assertTrue(results.get(1).hasError());
    assertEquals(QueryBatchErrorCode.PointNotFound, results.get(1).getError().getCode());
    assertEquals(id(424242), results.get(1).getError().getPointId());

    // Same through the convenience overload.
    results =
        client
            .queryBatchAsync(
                testName, request.getQueryPointsList(), null, BatchErrorMode.FailQuery, null)
            .get();
    assertEquals(2, results.size());
    assertFalse(results.get(0).hasError());
    assertTrue(results.get(1).hasError());
  }

  @Test
  public void queryWithMaxSparseDims() throws ExecutionException, InterruptedException {
    client
        .createCollectionAsync(
            CreateCollection.newBuilder()
                .setCollectionName(testName)
                .setSparseVectorsConfig(
                    SparseVectorConfig.newBuilder()
                        .putMap("sparse", SparseVectorParams.getDefaultInstance())
                        .build())
                .build())
        .get();
    client
        .upsertAsync(
            testName,
            ImmutableList.of(
                PointStruct.newBuilder()
                    .setId(id(1))
                    .setVectors(
                        namedVectors(
                            ImmutableMap.of(
                                "sparse",
                                vector(
                                    ImmutableList.of(0.1f, 0.9f, 0.5f),
                                    ImmutableList.of(1, 2, 3)))))
                    .build(),
                PointStruct.newBuilder()
                    .setId(id(2))
                    .setVectors(
                        namedVectors(
                            ImmutableMap.of(
                                "sparse",
                                vector(ImmutableList.of(0.7f, 0.2f), ImmutableList.of(1, 4)))))
                    .build()))
        .get();

    List<ScoredPoint> points =
        client
            .queryAsync(
                QueryPoints.newBuilder()
                    .setCollectionName(testName)
                    .setUsing("sparse")
                    .setQuery(
                        nearest(ImmutableList.of(0.3f, 0.8f, 0.1f), ImmutableList.of(1, 2, 4)))
                    .setParams(SearchParams.newBuilder().setMaxSparseDims(2).build())
                    .build())
            .get();

    assertFalse(points.isEmpty());
  }

  @Test
  public void queryWithSampling() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    List<ScoredPoint> points =
        client
            .queryAsync(
                QueryPoints.newBuilder()
                    .setCollectionName(testName)
                    .setQuery(sample(Sample.Random))
                    .setLimit(1)
                    .build())
            .get();

    assertEquals(1, points.size());
  }

  @Test
  public void queryFormula() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    Expression score = variable("$score");
    List<ScoredPoint> points =
        client
            .queryAsync(
                QueryPoints.newBuilder()
                    .setCollectionName(testName)
                    .addPrefetch(PrefetchQuery.newBuilder().setQuery(nearest(3.5f, 4.5f)).build())
                    .setQuery(
                        formula(
                            Formula.newBuilder()
                                .setExpression(
                                    sum(
                                        SumExpression.newBuilder()
                                            .addSum(
                                                max(
                                                    MaxExpression.newBuilder()
                                                        .addMax(score)
                                                        .addMax(constant(2))
                                                        .build()))
                                            .addSum(
                                                min(
                                                    MinExpression.newBuilder()
                                                        .addMin(score)
                                                        .addMin(constant(0))
                                                        .build()))
                                            .addSum(acosh(constant(1)))
                                            .build()))
                                .build()))
                    .build())
            .get();

    assertEquals(2, points.size());
    points.forEach(point -> assertEquals(2.0f, point.getScore(), 1e-6f));
  }

  @Test
  public void queryText() throws ExecutionException, InterruptedException {
    client
        .createCollectionAsync(
            testName, VectorParams.newBuilder().setDistance(Distance.Dot).setSize(4).build())
        .get();

    UpdateResult result =
        client
            .createPayloadIndexAsync(
                testName,
                "title",
                PayloadSchemaType.Text,
                PayloadIndexParams.newBuilder()
                    .setTextIndexParams(
                        TextIndexParams.newBuilder()
                            .setTokenizer(TokenizerType.Word)
                            .setScoring(
                                TextScoringParams.newBuilder()
                                    .setType(TextScoringType.Bm25)
                                    .build())
                            .build())
                    .build(),
                true,
                null,
                null)
            .get();
    assertEquals(UpdateStatus.Completed, result.getStatus());

    client
        .upsertAsync(
            testName,
            ImmutableList.of(
                textPoint(1, "title", "vector search engine"),
                textPoint(2, "title", "search search search"),
                textPoint(3, "title", "relational database")))
        .get();

    List<ScoredPoint> points =
        client
            .queryAsync(
                QueryPoints.newBuilder()
                    .setCollectionName(testName)
                    .setQuery(text("vector search"))
                    .setUsing("title")
                    .build())
            .get();

    assertEquals(2, points.size());
    assertEquals(id(1), points.get(0).getId());
    assertEquals(id(2), points.get(1).getId());

    List<ScoredPoint> tuned =
        client
            .queryAsync(
                QueryPoints.newBuilder()
                    .setCollectionName(testName)
                    .setQuery(
                        text(
                            TextQuery.newBuilder()
                                .setQuery("vector search")
                                .setBm25(Bm25Params.newBuilder().setK(2.0f).setB(0.5f).build())
                                .build()))
                    .setUsing("title")
                    .build())
            .get();

    assertEquals(2, tuned.size());
    assertNotEquals(points.get(0).getScore(), tuned.get(0).getScore());
  }

  @Test
  public void scrollWithSubstringMatch() throws ExecutionException, InterruptedException {
    client
        .createCollectionAsync(
            testName, VectorParams.newBuilder().setDistance(Distance.Dot).setSize(4).build())
        .get();

    client
        .createPayloadIndexAsync(testName, "sku", PayloadSchemaType.Keyword, null, true, null, null)
        .get();
    client
        .upsertAsync(
            testName,
            ImmutableList.of(textPoint(1, "sku", "AB-1234-XY"), textPoint(2, "sku", "CD-5678-XY")))
        .get();

    List<RetrievedPoint> points =
        client
            .scrollAsync(
                ScrollPoints.newBuilder()
                    .setCollectionName(testName)
                    .setFilter(Filter.newBuilder().addMust(matchSubstring("sku", "1234")).build())
                    .build())
            .get()
            .getResultList();

    assertEquals(1, points.size());
    assertEquals(id(1), points.get(0).getId());
  }

  @Test
  public void scrollWithCodeTokenizer() throws ExecutionException, InterruptedException {
    client
        .createCollectionAsync(
            testName, VectorParams.newBuilder().setDistance(Distance.Dot).setSize(4).build())
        .get();

    client
        .createPayloadIndexAsync(
            testName,
            "source",
            PayloadSchemaType.Text,
            PayloadIndexParams.newBuilder()
                .setTextIndexParams(
                    TextIndexParams.newBuilder().setTokenizer(TokenizerType.Code).build())
                .build(),
            true,
            null,
            null)
        .get();
    client
        .upsertAsync(
            testName,
            ImmutableList.of(
                textPoint(10, "source", "fn getUserName() {}"),
                textPoint(11, "source", "fn deleteFile() {}")))
        .get();

    List<RetrievedPoint> points =
        client
            .scrollAsync(
                ScrollPoints.newBuilder()
                    .setCollectionName(testName)
                    .setFilter(
                        Filter.newBuilder().addMust(matchText("source", "get_user_name")).build())
                    .build())
            .get()
            .getResultList();

    assertEquals(1, points.size());
    assertEquals(id(10), points.get(0).getId());
  }

  @Test
  public void createNestedFieldIndex() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    UpdateResult result =
        client
            .createPayloadIndexAsync(
                testName,
                "offers[].price",
                PayloadSchemaType.Float,
                PayloadIndexParams.newBuilder()
                    .setFloatIndexParams(FloatIndexParams.newBuilder().setNested("offers").build())
                    .build(),
                true,
                null,
                null)
            .get();

    assertEquals(UpdateStatus.Completed, result.getStatus());
  }

  @Test
  public void queryGroups() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    client
        .upsertAsync(
            testName,
            ImmutableList.of(
                PointStruct.newBuilder()
                    .setId(id(10))
                    .setVectors(VectorsFactory.vectors(30f, 31f))
                    .putAllPayload(ImmutableMap.of("foo", value("hello")))
                    .build()))
        .get();
    // 3 points in total, 2 with "foo" = "hello" and 1 with "foo" = "goodbye"

    List<PointGroup> groups =
        client
            .queryGroupsAsync(
                QueryPointGroups.newBuilder()
                    .setCollectionName(testName)
                    .setQuery(nearest(ImmutableList.of(10.4f, 11.4f)))
                    .setGroupBy("foo")
                    .setGroupSize(2)
                    .setLimit(10)
                    .build())
            .get();

    assertEquals(2, groups.size());
    // A group with 2 hits because of 2 points with "foo" = "hello"
    assertEquals(1, groups.stream().filter(g -> g.getHitsCount() == 2).count());
    // A group with 1 hit because of 1 point with "foo" = "goodbye"
    assertEquals(1, groups.stream().filter(g -> g.getHitsCount() == 1).count());
  }

  @Test
  public void searchMatrixOffsets() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    Points.SearchMatrixOffsets offsets =
        client
            .searchMatrixOffsetsAsync(
                Points.SearchMatrixPoints.newBuilder()
                    .setCollectionName(testName)
                    .setSample(3)
                    .setLimit(2)
                    .build())
            .get();

    // Number of ids matches the limit
    assertEquals(2, offsets.getIdsCount());
  }

  @Test
  public void searchMatrixPairs() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    Points.SearchMatrixPairs pairs =
        client
            .searchMatrixPairsAsync(
                Points.SearchMatrixPoints.newBuilder()
                    .setCollectionName(testName)
                    .setSample(3)
                    .setLimit(2)
                    .build())
            .get();

    // Number of ids matches the limit
    assertEquals(2, pairs.getPairsCount());
  }

  @Test
  public void facets() throws ExecutionException, InterruptedException {
    createAndSeedCollection(testName);

    // create payload index for "foo" field
    UpdateResult result =
        client
            .createPayloadIndexAsync(
                testName, "foo", PayloadSchemaType.Keyword, null, null, null, null)
            .get();

    assertEquals(UpdateStatus.Completed, result.getStatus());

    List<Points.FacetHit> facets =
        client
            .facetAsync(
                Points.FacetCounts.newBuilder()
                    .setCollectionName(testName)
                    .setKey("foo")
                    .setLimit(2)
                    .build())
            .get();

    // Number of facets matches the limit
    assertEquals(2, facets.size());
    // validate hits
    assertEquals(
        1,
        facets.stream()
            .filter(f -> f.getValue().getStringValue().equals("hello") && f.getCount() == 1)
            .count());
    assertEquals(
        1,
        facets.stream()
            .filter(f -> f.getValue().getStringValue().equals("goodbye") && f.getCount() == 1)
            .count());
  }

  private void createAndSeedCollection(String collectionName)
      throws ExecutionException, InterruptedException {
    CreateCollection request =
        CreateCollection.newBuilder()
            .setCollectionName(collectionName)
            .setVectorsConfig(
                VectorsConfig.newBuilder()
                    .setParams(
                        VectorParams.newBuilder().setDistance(Distance.Cosine).setSize(2).build())
                    .build())
            .build();

    client.createCollectionAsync(request).get();

    UpdateResult result =
        client
            .upsertAsync(
                collectionName,
                ImmutableList.of(
                    PointStruct.newBuilder()
                        .setId(id(8))
                        .setVectors(VectorsFactory.vectors(ImmutableList.of(3.5f, 4.5f)))
                        .putAllPayload(
                            ImmutableMap.of(
                                "foo", value("hello"),
                                "bar", value(1),
                                "date", value("2021-01-01T00:00:00Z")))
                        .build(),
                    PointStruct.newBuilder()
                        .setId(id(9))
                        .setVectors(VectorsFactory.vectors(ImmutableList.of(10.5f, 11.5f)))
                        .putAllPayload(
                            ImmutableMap.of(
                                "foo", value("goodbye"),
                                "bar", value(2),
                                "date", value("2024-01-02T00:00:00Z")))
                        .build()))
            .get();
    assertEquals(UpdateStatus.Completed, result.getStatus());
  }

  private static PointStruct textPoint(long id, String field, String text) {
    return PointStruct.newBuilder()
        .setId(id(id))
        .setVectors(vectors(0.1f, 0.2f, 0.3f, 0.4f))
        .putPayload(field, value(text))
        .build();
  }
}
