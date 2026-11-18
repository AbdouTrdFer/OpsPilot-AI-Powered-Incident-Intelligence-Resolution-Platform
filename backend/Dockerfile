FROM eclipse-temurin:17-jdk-jammy AS build

WORKDIR /workspace

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw --batch-mode --no-transfer-progress dependency:go-offline

COPY src/ src/
RUN ./mvnw --batch-mode --no-transfer-progress -DskipTests package

FROM eclipse-temurin:17-jre-jammy

RUN groupadd --system opspilot \
    && useradd --system --gid opspilot --home-dir /app --shell /usr/sbin/nologin opspilot

WORKDIR /app

COPY --from=build --chown=opspilot:opspilot \
    /workspace/target/opspilot-backend-*.jar app.jar

USER opspilot

EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
