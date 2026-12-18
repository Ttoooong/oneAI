# 构建阶段
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace
# 先只拷各模块的 pom.xml 预热依赖层，源码改动不会让依赖缓存失效。
COPY pom.xml .
COPY oneai-common/pom.xml oneai-common/
COPY oneai-contract/pom.xml oneai-contract/
COPY oneai-dal/pom.xml oneai-dal/
COPY oneai-ai/pom.xml oneai-ai/
COPY oneai-graph/pom.xml oneai-graph/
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
# 用固定 jar 名而不是通配符：通配符在产物缺失时才会报错，
# 而这里能让镜像构建在拷贝阶段就直接失败，问题更早暴露。
COPY --from=build /workspace/oneai-bootstrap/target/oneai-bootstrap-0.1.0-SNAPSHOT.jar app.jar
# 以非 root 运行：容器逃逸时不再自带 root 权限。
RUN groupadd --system oneai && useradd --system --gid oneai --home-dir /app oneai \
    && mkdir -p /app/data/files \
    && chown -R oneai:oneai /app
USER oneai
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD wget -qO- http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
