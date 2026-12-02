# Builds the NodeFileSync server image.
ARG RUNTIME_IMAGE=eclipse-temurin:25-jre

FROM maven:3.9.11-eclipse-temurin-25 AS build
WORKDIR /src
COPY . .
RUN mvn -B -q package -DskipTests -pl nodefilesync-server-cli -am

FROM ${RUNTIME_IMAGE}
COPY --from=build /src/nodefilesync-server-cli/target/lib/ /opt/nodefilesync/lib/
COPY --from=build /src/nodefilesync-server-cli/target/nodefilesync-server-cli-*.jar /opt/nodefilesync/nodefilesync.jar
RUN printf '#!/bin/sh\nexec java --enable-native-access=ALL-UNNAMED -jar /opt/nodefilesync/nodefilesync.jar "$@"\n' > /usr/local/bin/nodefilesync \
    && chmod 755 /usr/local/bin/nodefilesync
ENV NODEFILESYNC_STATE=/state NODEFILESYNC_FILES=/files NODEFILESYNC_LISTEN=0.0.0.0:7443
ENTRYPOINT ["nodefilesync"]
CMD ["admin", "start"]
