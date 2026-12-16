# Dagger Overridable

There may be scenarios where you want to bind/provide implementations
specifically for launcher and override them in a derivative, consider the
following pattern on how to best achieve that.

## Pattern

Dagger Modules

```sh
filegroup {
    name: "launcher-dagger-overridable",
    srcs: ["dagger_overridable/**/*.kt"],
}
```

Launcher included dagger module

```sh
android_app {
    name: "Launcher3",
    ...
    srcs: [
        ":launcher-src",
        ":launcher-dagger-overridable", // base modules
    ],
```

Derivative included dagger module

```sh
filegroup {
    name: "launcher-derivative-dagger-override",
    srcs: ["derivate_dagger_override/**/*.kt"],
}
```

```sh
android_app {
    name: "Launcher3-derivative",
    ...
    srcs: [
        ":launcher-src",
        ":launcher-derivative-dagger-override", // overridden implementation
    ],
```
