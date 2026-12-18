# 构建阶段
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace
# 先只拷贝 pom 做依赖预热：pom 不变时可以复用这一层缓存
COPY pom.xml .
COPY oneai-common/pom.xml oneai-common/
COPY oneai-contract/pom.xml oneai-contract/
COPY oneai-dal/pom.xml oneai-dal/
COPY oneai-ai/pom.xml oneai-ai/
COPY oneai-kb/pom.xml oneai-kb/
COPY oneai-chat/pom.xml oneai-chat/
COPY oneai-account/pom.xml oneai-account/
COPY oneai-api/pom.xml oneai-api/
COPY oneai-bootstrap/pom.xml oneai-bootstrap/
RUN mvn -B -q dependency:go-offline
COPY . .
RUN mvn -B -q -DskipTests package

# 运行阶段
FROM eclipse-temurin:17-jre
WORKDIR /app

# 以非 root 运行，降低容器逃逸后的影响面
RUN groupadd --system oneai && useradd --system --gid oneai --home-dir /app oneai

# 上传文件与本地对象存储的落盘目录
RUN mkdir -p /app/data/files && chown -R oneai:oneai /app

# 固定 jar 名：通配符会把 Spring Boot 重打包前的 original jar 也匹配进来，导致 COPY 失败
COPY --from=build /workspace/oneai-bootstrap/target/oneai-bootstrap-0.1.0-SNAPSHOT.jar app.jar
RUN chown oneai:oneai /app/app.jar

USER oneai
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD wget -qO- http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
