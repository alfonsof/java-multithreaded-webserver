# Java Multithreaded Webserver

A lightweight, multithreaded HTTP web server built from scratch in Java, featuring a custom fixed thread-pool architecture, configurable socket timeouts, HTTP status/error handling, and static file or directory serving.

This project is the Java counterpart of the multithreaded static web server family, alongside:

- [go-webserver](https://github.com/alfonsof/go-webserver) — Go implementation
- [python-multithreaded-webserver](https://github.com/alfonsof/python-multithreaded-webserver) — Python implementation

## Key Features

* **Custom Thread-Pooling Architecture:** Manages concurrent client connections via a fixed thread pool (`ThreadPooledWebServer` and `HttpWorker`).
* **Socket & I/O Management:** Configures read timeouts on client sockets for request lines and headers to protect against stalled connections.
* **Static File & Directory Serving:** Resolves request URIs against a configurable document root (`www/`), maps common MIME types (HTML, CSS, JS, images, PDF), serves `index.html` when present, generates HTML directory listings when enabled, and redirects directory requests missing a trailing `/` with `301 Moved Permanently`.
* **Robust Error Handling & Logging:** Produces standard HTTP responses (`200 OK`, `301 Moved Permanently`, `400 Bad Request`, `404 Not Found`, `408 Request Timeout`, `500 Server Error`, `501 Not Implemented`) integrated with **Log4j2**.
* **Externalized Configuration:** Reads runtime settings from `webserver.properties` on the classpath with sensible defaults.

## Configuration

Customize the server via `webserver.properties`:

* `ServerPort`: Port the server listens on (default: `9090`).
* `DocumentRoot`: Root directory from which static files are served (default: `www/`).
* `DirectoryListing`: Enables or disables HTML directory listings when a directory has no `index.html` (`y` or `n`; default: `y`).
* `ThreadsNumber`: Number of worker threads in the thread pool (default: `32`).

## Requirements

Before building and running the project, make sure you have the following installed:

- **Java (JDK) 21 or later** — required to compile and run the server
- **Apache Maven 3.x** — required for dependency management, build, and testing
- **Optional:** SonarQube / SonarScanner CLI — for static code analysis and coverage repo

You can verify your local setup with:

```bash
java -version
mvn -version
```

## Libraries

* **SLF4J + Apache Log4j 2:** Logging facade (`SLF4J`) backed by `Log4j 2` for console and rolling file logging in `logs/` (configured via `log4j2.xml`).
* **JUnit 5:** Unit and integration test suite (`WebServerIT`).
* **Apache HttpComponents 5:** HTTP client used in integration tests (`WebServerIT`).

## Build & Run

### 1. Build the JAR file
Create `webserver.jar` with all dependencies using **Maven:**

`mvn package`

### 2. Run the Web Server
* **Default logging** (errors only to console):
  ```bash
  java -jar webserver.jar
  ```
* **Custom Log4j2 configuration** (detailed logs to console and `logs/` directory):
  ```bash
  java -Dlog4j.configurationFile=resources/log4j2.xml -jar webserver.jar
  ```
Once started, open `http://localhost:9090` in your browser.

### 3. Sample Files in `www/`
The document root includes test files such as `index.html`, `images.html` (with associated `.gif` images), subdirectories (`dir/dir.html`), and various sample formats under `www/test-files/` (`.gif`, `.jpg`, `.png`, `.doc`, `.docx`, `.pdf`, `.xls`, `.xlsx`).

  | File		    | Comment                                   |
  | ---------------------- | ----------------------------------------- |
  | index.html		| Sample HTML page                          |
  | images.html	| HTML page referencing multiple images            |
  | img/*.gif		| GIF images used by images.html               |
  | dir/dir.html	| HTML page inside a subdirectory   |
  | test-files/imggiftest.gif	| Sample GIF image                |
  | test-files/imgjpgtest.jpg	| Sample JPG image                |
  | test-files/imgpngtest.png	| Sample PNG image                |
  | test-files/pdftest.pdf		| Sample PDF document                       |  
  | test-files/wordtest.doc	| Sample Word 97-2004 document              |
  | test-files/wordtest.docx	| Sample Word document                      |
  | test-files/exceltest.xls	| Sample Excel 97-2004 spreadsheet          |
  | test-files/exceltest.xlsx	| Sample Excel spreadsheet                  |

## Testing

Run unit tests only:

```bash
mvn test -Dtest=!*IT
```

Run integration tests (`WebServerIT`) with the server running:

  ```bash
  mvn test -Dtest=WebServerIT
  ```

## Quick tests

```bash
# Normal request (200 - OK)
curl -i http://localhost:9090/

# Headers only (200 - OK)
curl -I http://localhost:9090/

# Not valid characters (400 - Bad Request)
curl -i http://localhost:9090/file%00.txt

# Path traversal attempt (403 - Forbidden)
curl -i --path-as-is http://localhost:9090/../../etc/passwd

# Missing file (404 - Not Found)
curl -i http://localhost:9090/does-not-exist.html

# Hidden file (404 - Not Found)
curl -i http://localhost:9090/.hidden-file

# Directory listing (a directory without index.html)
curl -i http://localhost:9090/test-files/

# Directory listing (a directory without index.html) redirect without trailing slash (301 - Moved Permanently) 
curl -i http://localhost:9090/test-files

# Request timeout (408): send an incomplete request and wait for socket_timeout seconds
python -c "import socket; s = socket.create_connection(('localhost', 9090)); s.sendall(b'GET / HTTP/1.1\r\nHost: x'); print(s.recv(1024).decode())"

# Not Implemented (501)
curl -i -X POST http://localhost:9090/
```

## Code Quality (SonarQube)

The repository includes `sonar-project.properties` for static analysis with **SonarQube** and **SonarScanner CLI**.

### 1. Configuration (`sonar-project.properties`)

Ensure the properties match your local SonarQube instance and compiled paths:

```properties
sonar.projectKey=io.github.alfonsof:java-multithreaded-webserver
sonar.projectName=Java Multithreaded Webserver
sonar.projectVersion=1.1.2

sonar.sources=src/main/java
sonar.tests=src/test/java
sonar.java.binaries=target/classes
sonar.java.test.binaries=target/test-classes

sonar.sourceEncoding=UTF-8
sonar.java.source=21

sonar.coverage.jacoco.xmlReportPaths=target/site/jacoco/jacoco.xml
```

### 2. Run Analysis

  Execute:

     ```bash
     mvn clean verify org.sonarsource.scanner.maven:sonar-maven-plugin:sonar -Dsonar.projectKey=java-multithreaded-webserver -Dsonar.projectName='java-multithreaded-webserver' -Dsonar.host.url=http://localhost:9000 -Dsonar.token=<YOUR_SONAR_TOKEN>
      ```
    
  or if you have **SonarScanner CLI** installed in your PATH and configured to align with the server:
    
  1. Compile the project, execute test and generates `target/site/jacoco/jacoco.xml`, so SonarScanner can inspect the bytecode:

     ```bash
     mvn clean test
     ```

  2. Run **SonarScanner CLI** pointing to your SonarQube server (`http://localhost:9000` by default) with your generated project token:

     ```bash
     sonar-scanner -Dsonar.host.url=http://localhost:9000 -Dsonar.token=<YOUR_SONAR_TOKEN>
     ```

   
     On Windows
     ```bash
     sonar-scanner "-Dsonar.host.url=http://localhost:9000" "-Dsonar.token=<YOUR_SONAR_TOKEN>"
     ```

### 3. View Analysis
View the analysis report at `http://localhost:9000`.

## Documentation

### Javadoc (Maven)
Generate the standard Java API documentation using Maven:

```bash
mvn javadoc:javadoc
```
Open `target/site/apidocs/index.html` in your browser.

### Doxygen
Generate extended documentation (requires [Doxygen](https://doxygen.nl) installed):

```bash
doxygen Doxyfile
```
Open `target/doxygen/html/index.html` in your browser.

## Known limitations

- No `keep-alive`: one connection per request.
- Directory listings show file names, modification dates and sizes only, with no sorting options.
- No `POST`, request bodies or HTTPS.
- Hidden files are always blocked, including useful ones such as `.well-known/`.

## License

This code is released under the MIT License. See LICENSE file.
