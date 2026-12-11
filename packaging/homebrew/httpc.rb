class Httpc < Formula
  desc "Run .http files from the terminal, in CI and from a coding agent"
  homepage "https://dan323.github.io/http-client/"
  url "https://github.com/dan323/http-client/releases/download/v1.0.0/httpc-1.0.0.tar"
  sha256 "3bc335f49e210a3e154e1315fc78bc0e9b413b3a083e8b2abc556df7454d63ef"
  license "MIT"

  depends_on "openjdk@21"

  def install
    rm Dir["bin/*.bat"]
    libexec.install Dir["*"]
    (bin/"httpc").write_env_script libexec/"bin/httpc", Language::Java.overridable_java_home_env("21")
  end

  test do
    (testpath/"a.http").write "GET https://example.com/\n"
    assert_match "GET", shell_output("#{bin}/httpc --list #{testpath}/a.http")
  end
end
