package inha.gdgoc.domain.resource.enums;

import lombok.Getter;

@Getter
public enum S3KeyType {

    study("study"),
    recruitCore("recruit/core"),
    recruitMember("recruit/member"),
    profile("profile"),
    boardEvent("board/event"),
    boardNotice("board/notice"),
    boardFree("board/free"),
    landing("landing"),
    club("club"),
    clubActivity("club/activity"),
    clubPost("club/post"),
    clubGoal("club/goal");

    private final String value;

    S3KeyType(String value) {
        this.value = value;
    }

    /** 이 용도로 해당 사용자가 올린 객체의 키가 시작하는 경로. */
    public String prefixOf(Long userId) {
        return "user/%d/%s/".formatted(userId, value);
    }
}
