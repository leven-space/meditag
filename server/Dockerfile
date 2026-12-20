# 构建阶段：用仓库自带 wrapper，保证与本地一致的 Gradle 8.10.2
FROM eclipse-temurin:17-jdk AS build

USER root
WORKDIR /workspace

COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
RUN chmod +x gradlew

# 先只拷构建脚本，依赖层可缓存
RUN ./gradlew dependencies --no-daemon --quiet || true

COPY src ./src
RUN ./gradlew bootJar --no-daemon -x test \
    && cp "$(find build/libs -maxdepth 1 -name '*.jar' ! -name '*-plain.jar' | head -n 1)" /workspace/app.jar

# 运行阶段：只带 JRE，非 root 运行
FROM eclipse-temurin:17-jre

WORKDIR /app
RUN useradd --system --uid 10001 meditag
COPY --from=build /workspace/app.jar /app/app.jar

USER meditag
EXPOSE 8080
ENV SPRING_PROFILES_ACTIVE=postgres
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
