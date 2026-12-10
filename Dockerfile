# Build and runtime for auth-service. No secrets belong in this image.
FROM eclipse-temurin:21.0.13.1_2-jdk-jammy AS build
WORKDIR /src
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
COPY src src
RUN chmod +x gradlew \
    && ./gradlew bootJar --no-daemon -x test \
    && cp build/libs/auth-service-ms-*.jar /src/auth-service.jar

FROM eclipse-temurin:21.0.13.1_2-jre-jammy
RUN groupadd --system --gid 10001 auth \
    && useradd --system --uid 10001 --gid auth --home-dir /app --shell /usr/sbin/nologin auth
WORKDIR /app
COPY --from=build /src/auth-service.jar /app/auth-service.jar
USER 10001
ENV SPRING_PROFILES_ACTIVE=container
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/auth-service.jar"]
