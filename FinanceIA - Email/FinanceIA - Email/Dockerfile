FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /app

COPY pom.xml .
RUN mvn -q dependency:go-offline
COPY src ./src
RUN mvn -q package -DskipTests

FROM eclipse-temurin:21-jre

WORKDIR /app

RUN groupadd --system --gid 10001 spring && \
    useradd --system \
    --uid 10001 \
    --gid 10001 \
    --home-dir /app \
    --shell /usr/sbin/nologin \
    spring

COPY --from=build --chown=10001:10001 /app/target/*.jar app.jar
USER 10001:10001

ENTRYPOINT ["java", "-jar", "app.jar"]