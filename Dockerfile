# 构建阶段
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY pom.xml .
COPY oneai-common/pom.xml oneai-common/
COPY oneai-contract/pom.xml oneai-contract/
COPY oneai-dal/pom.xml oneai-dal/
COPY oneai-ai/pom.xml oneai-ai/
COPY oneai-kb/pom.xml oneai-kb/
COPY oneai-chat/pom.xml oneai-chat/
COPY oneai-studio/pom.xml oneai-studio/
COPY oneai-account/pom.xml oneai-account/
COPY oneai-api/pom.xml oneai-api/
COPY oneai-bootstrap/pom.xml oneai-bootstrap/
RUN mvn -B -q dependency:go-offline
COPY . .
RUN mvn -B -q -DskipTests package

# 运行阶段
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /workspace/oneai-bootstrap/target/oneai-bootstrap-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
