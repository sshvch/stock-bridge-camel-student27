FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN mvn -B package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/target/stock-bridge-1.0.0.jar ./stock-bridge.jar
COPY --from=build /build/target/dependency ./lib
ENTRYPOINT ["java", "-Dorg.slf4j.simpleLogger.defaultLogLevel=warn", "-cp", "/app/stock-bridge.jar:/app/lib/*", "course.stock.Main"]
CMD ["collect"]
