# Testing

Fast commands, all offline (`-o`). Run from the repository root.

| Goal | Command |
| --- | --- |
| Run the whole unit test suite | `mvn -o -q test` |
| Run one test class | `mvn -o -q test -Dtest=SqliteStorageTest` |
| Run several classes | `mvn -o -q test -Dtest=FactionManagerTest,DatabaseExecutorTest` |
| Compile only (main and test sources, no tests) | `mvn -o -q -DskipTests compile` |

Notes:

- `test` does not build the shaded or assembled plugin jar. The assembly step is bound to the `package` phase, so `mvn -o -q test` never runs it.
- Surefire forks one JVM per CPU core (`forkCount=1C`) and reuses each fork for several test classes. Classes in the same fork share a JVM, so a test must not rely on static state left by another class.
- The unit tests start no server and use no real sleeps. SQLite tests write under `target/` and create their own temporary database per test.
