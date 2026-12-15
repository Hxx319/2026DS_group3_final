# Boogle 的雲端部署（Render 等支援 Docker 的主機）。
# 第一階段：用 Maven 打包成 jar（不跑測試；測試請在本機或 PR 時跑）
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY final/ ./
RUN sh mvnw -B -q -DskipTests package

# 第二階段：只放執行需要的東西
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
# 接受外部連線、擋住爬蟲抓內部網路、記憶體依主機大小調整
ENV BOOGLE_ADDRESS=0.0.0.0 \
    BOOGLE_BLOCK_PRIVATE_HOSTS=true \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
EXPOSE 8080
CMD ["java", "-jar", "app.jar"]
