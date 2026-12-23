FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY src/main/java/com/habitrain/core/sync/SyncRelay.java src/main/java/com/habitrain/core/sync/SyncReplica.java src/main/java/com/habitrain/core/sync/SyncTransport.java ./
RUN javac --release 21 -d /classes *.java

FROM eclipse-temurin:21-jre
WORKDIR /srv
RUN mkdir data && chown 10001:10001 data
COPY --from=build /classes ./classes
USER 10001:10001
EXPOSE 28465
ENTRYPOINT ["java", "-Xmx384m", "-cp", "classes", "com.habitrain.core.sync.SyncRelay", "/run/secrets/cluster", "data", "28465"]
