# Immagine in tre passaggi: interfaccia React -> JAR Spring Boot -> runtime leggero.
# L'immagine non contiene segreti: le variabili arrivano a runtime (docker compose + file .env).

FROM node:22-alpine AS frontend
WORKDIR /build/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM maven:3.9-eclipse-temurin-21 AS backend
WORKDIR /build
COPY pom.xml ./
RUN mvn -q -B dependency:go-offline
COPY src ./src
COPY data ./data
COPY knowledge ./knowledge
COPY --from=frontend /build/frontend/dist ./frontend/dist
RUN mvn -q -B -DskipTests package

FROM eclipse-temurin:21-jre
RUN useradd --system --create-home --uid 10001 app
WORKDIR /app
COPY --from=backend /build/target/retail-insight-api-*.jar app.jar
COPY --from=backend /build/data ./data
COPY --from=backend /build/knowledge ./knowledge
USER app
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
