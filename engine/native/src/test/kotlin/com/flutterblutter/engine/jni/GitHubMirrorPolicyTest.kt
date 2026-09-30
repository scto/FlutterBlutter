package com.flutterblutter.engine.jni

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GitHubMirrorPolicyTest {
    @Test
    fun `candidate URLs retain the GitHub repository path`() {
        val repository = "https://github.com/dart-lang/sdk.git"

        assertThat(GitHubMirrorPolicy.candidates.map { it.urlFor(repository) }).containsExactly(
            "https://github.com/dart-lang/sdk.git",
            "https://v6.gh-proxy.org/https://github.com/dart-lang/sdk.git",
            "https://ghproxy.imciel.com/https://github.com/dart-lang/sdk.git",
            "https://xget.xi-xu.me/gh/dart-lang/sdk.git",
            "https://github-proxy.memory-echoes.cn/https://github.com/dart-lang/sdk.git",
            "https://gh.llkk.cc/https://github.com/dart-lang/sdk.git",
            "https://ghproxy.net/https://github.com/dart-lang/sdk.git",
            "https://gh-proxy.com/https://github.com/dart-lang/sdk.git",
        ).inOrder()
    }

    @Test(expected = IllegalArgumentException::class)
    fun `non GitHub URLs cannot be rewritten`() {
        GitHubMirrorPolicy.candidates.first().urlFor("https://example.com/source.git")
    }
}
