# Build

# Build everything from maven

- `mvn clean install -P gradlePluin`

# Build just the project

- Run at least once `mvn clean install -P gradlePluin`
- `./gradlew build -PjoobyVersion=${project.version}` (project.version is the current version of project built in previous step)

# Test changes locally

- First run `mvn clean install -P gradlePluin`
- Previous step install plugin in `.m2/repository`
- Creates a gradle project
- Go to `settings.gradle` and add these lines

```groovy
pluginManagement {
    repositories {
        mavenLocal()
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = 'your project name'
```

# Build-time templates

For templates compiled by an annotation processor, configure the application's `build.gradle`:

```groovy
tasks.named('joobyRun') {
    watchDirs = ['web']
    compileExtensions = ['java', 'kt', 'hbs']
}

tasks.named('compileJava', JavaCompile) {
    inputs.files(fileTree('web') {
        include '**/*.hbs'
    })
    .withPropertyName('templates')
    .withPathSensitivity(PathSensitivity.RELATIVE)
}
```

`watchDirs` adds directories to Jooby's file watcher. Paths are absolute or relative to the project
directory. Source directories, resource directories and `conf` are already watched, so additional
watch directories are only necessary for custom locations such as `web`.

`compileExtensions` requests a build when a matching file changes. The `compileJava` inputs ensure
Gradle reruns Java compilation and annotation processing when template contents change. The
application restarts only after a successful build, without touching Java source files.

Both settings are needed: watching a directory does not declare compiler inputs, and declaring
compiler inputs does not add that directory to Jooby's watcher. The same configuration applies to
`joobyTestRun`; declare inputs on the compile task that runs the template processor.

Gradle fingerprints file contents, so a timestamp-only touch does not necessarily trigger
compilation. Template input changes cause full Java recompilation; this setup does not provide
per-template incremental compilation.
