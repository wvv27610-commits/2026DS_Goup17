# Goo狗 Search 的 Docker 映像檔（Stage 5：放上網路）
# 雲端主機（例如 Render）會照這個檔案自動編譯、啟動，不需要先在自己電腦上打包。

# ---- 第一階段：用 Maven 編譯成 jar（跳過測試，測試在自己電腦上跑）----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
# 先只複製 pom.xml 下載套件：pom 沒變時這一層會被快取，下次部署比較快
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package

# ---- 第二階段：只放執行需要的 JRE 和 jar，映像檔小很多 ----
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/dsfinal-*.jar app.jar

# 使用雲端設定（src/main/resources/application-cloud.properties）：同時下載數、快取、每日次數上限
ENV SPRING_PROFILES_ACTIVE=cloud
# 免費方案只有 512 MB 記憶體、CPU 很少：
#   MaxRAMPercentage=60   Java heap 最多用 60% 記憶體，其他留給執行緒、類別資料
#   UseSerialGC           最省記憶體、最省 CPU 的垃圾回收
#   TieredStopAtLevel=1   只用簡單的即時編譯，啟動比較快
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xss512k -XX:ReservedCodeCacheSize=64m"

# 主機用環境變數 PORT 指定 port（application.properties：server.port=${PORT:8080}）
EXPOSE 8080
CMD ["java", "-jar", "app.jar"]
