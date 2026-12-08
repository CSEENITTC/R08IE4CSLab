scalacOptions ++= Seq(
  "-deprecation",
  "-feature",
  "-unchecked",
  "-language:reflectiveCalls",
)
scalaVersion := "2.13.14"
val chiselVersion = "6.5.0"
addCompilerPlugin("org.chipsalliance" % "chisel-plugin" % chiselVersion cross CrossVersion.full)
libraryDependencies += "org.chipsalliance" %% "chisel" % chiselVersion
libraryDependencies += "edu.berkeley.cs" %% "chiseltest" % "6.0.0"

// フラット配置の *Spec.scala を sbt test で直接実行できるように設定
Compile / unmanagedSources / excludeFilter := HiddenFileFilter || "*Spec.scala"
Test / unmanagedSources := (baseDirectory.value * "*Spec.scala").get
