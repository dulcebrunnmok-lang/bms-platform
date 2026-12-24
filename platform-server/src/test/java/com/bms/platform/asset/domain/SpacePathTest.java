package com.bms.platform.asset.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.shared.error.BizException;
import org.junit.jupiter.api.Test;

/**
 * 空间物化路径规则（domain-model 4.3）。
 */
class SpacePathTest {

    @Test
    void root_shouldStartWithIdAndDepthOne() {
        SpacePath path = SpacePath.root(101L);

        assertThat(path.value()).isEqualTo("/101/");
        assertThat(path.depth()).isEqualTo(1);
    }

    @Test
    void childOf_shouldAppendIdToParentPath() {
        SpacePath building = SpacePath.childOf(SpacePath.root(101L), 205L);

        assertThat(building.value()).isEqualTo("/101/205/");
        assertThat(building.depth()).isEqualTo(2);
    }

    @Test
    void childOf_whenDepthExceeded_shouldThrow() {
        SpacePath path = SpacePath.root(1L);
        for (long id = 2; id <= SpacePath.MAX_DEPTH; id++) {
            path = SpacePath.childOf(path, id);
        }
        SpacePath deepest = path;

        assertThatThrownBy(() -> SpacePath.childOf(deepest, 99L))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> assertThat(((BizException) ex).errorCode())
                        .isEqualTo(AssetErrorCode.SPACE_DEPTH_EXCEEDED));
    }

    @Test
    void isAncestorOrSelfOf_shouldNotMatchSiblingWithSharedPrefix() {
        SpacePath building = new SpacePath("/1/2/", 2);

        assertThat(building.isAncestorOrSelfOf("/1/2/")).isTrue();
        assertThat(building.isAncestorOrSelfOf("/1/2/30/")).isTrue();
        // "/1/20/" 与 "/1/2/" 只有字符串前缀相同，不是子树关系
        assertThat(building.isAncestorOrSelfOf("/1/20/")).isFalse();
        assertThat(building.isAncestorOrSelfOf("/1/3/")).isFalse();
    }

    @Test
    void rewriteDescendant_shouldReplacePrefixAndKeepRelativePath() {
        SpacePath oldPath = new SpacePath("/1/2/", 2);
        SpacePath moved = new SpacePath("/9/2/", 2);

        assertThat(oldPath.rewriteDescendant("/1/2/30/40/", moved)).isEqualTo("/9/2/30/40/");
        assertThat(oldPath.rewriteDescendant("/1/2/", moved)).isEqualTo("/9/2/");
    }

    @Test
    void constructor_whenPathMalformed_shouldReject() {
        assertThatThrownBy(() -> new SpacePath("1/2", 2)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SpacePath("/1/2/", 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
