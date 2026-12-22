# The API test suite. Set API_BASE_URL and API_COMMIT_SHA when running it.
FROM maven:3.9.16-eclipse-temurin-21
WORKDIR /suite
ENV MAVEN_CMD=mvn

COPY pom.xml allurerc.json ./
COPY scripts ./scripts
COPY src ./src
# Download the dependencies and the Allure runtime now, so test runs start quickly.
RUN mvn --batch-mode --no-transfer-progress test-compile allure:install

ENTRYPOINT ["bash", "scripts/run-tests.sh"]
