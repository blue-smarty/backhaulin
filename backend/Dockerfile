FROM node:22-alpine AS ocr
WORKDIR /build
COPY backend/package.json backend/package-lock.json ./
RUN npm ci --ignore-scripts --no-audit --no-fund
COPY backend/scripts ./scripts
RUN npm run prepare-ocr

FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY backend/pom.xml ./pom.xml
COPY backend/src ./src
COPY --from=ocr /build/src/main/resources/static/ocr ./src/main/resources/static/ocr
RUN mvn -B -ntp -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /build/target/backhaulin-1.0.0.jar /app/backhaulin.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/backhaulin.jar"]
