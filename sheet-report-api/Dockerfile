# Build context: the repository root (the image also needs sheet-report-pdf-worker).
# docker build -f sheet-report-api/Dockerfile .

FROM eclipse-temurin:21-jdk-noble AS build
WORKDIR /src
COPY sheet-report-api/mvnw sheet-report-api/pom.xml ./
COPY sheet-report-api/.mvn .mvn
RUN ./mvnw -q -B dependency:go-offline
COPY sheet-report-api/src src
RUN ./mvnw -q -B package -DskipTests && cp target/*.jar /src/app.jar

# Runtime: Playwright's image already has Node and a Chromium that works in a container, for PDF export.
# Keep this tag in step with the playwright version in sheet-report-pdf-worker/package-lock.json.
FROM mcr.microsoft.com/playwright:v1.65.2-noble
COPY --from=eclipse-temurin:21-jre-noble /opt/java/openjdk /opt/java/openjdk
ENV JAVA_HOME=/opt/java/openjdk \
    PATH="/opt/java/openjdk/bin:${PATH}" \
    SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError"

WORKDIR /app/pdf-worker
COPY sheet-report-pdf-worker/package.json sheet-report-pdf-worker/package-lock.json ./
# --ignore-scripts: the package's own "install" script downloads a browser; the image already has one.
RUN npm ci --omit=dev --ignore-scripts && npm cache clean --force
COPY sheet-report-pdf-worker/render.js ./

WORKDIR /app
COPY --from=build /src/app.jar app.jar
RUN mkdir -p /data/exports && chown -R pwuser:pwuser /data /app
USER pwuser
VOLUME /data
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
