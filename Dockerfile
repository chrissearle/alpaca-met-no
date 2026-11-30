# syntax=docker/dockerfile:1.29

# The build stage runs on the native build platform: the jars it produces are architecture independent,
# so Gradle never runs under QEMU emulation when building the arm64 image.
FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk AS build

WORKDIR /app
COPY . .

RUN ./gradlew clean installDist \
    && mkdir -p /app/appjar \
    && mv /app/build/install/alpaca-met-no/lib/alpaca-met-no-*.jar /app/appjar/

FROM eclipse-temurin:25-jre AS deploy

COPY --from=build /app/build/install/alpaca-met-no/bin /opt/app/bin
COPY --from=build /app/build/install/alpaca-met-no/lib /opt/app/lib

COPY --from=build /app/appjar/ /opt/app/lib/

ENV JAVA_OPTS="-Duser.timezone=UTC"

EXPOSE 11111/tcp 32227/udp

CMD ["/opt/app/bin/alpaca-met-no"]
