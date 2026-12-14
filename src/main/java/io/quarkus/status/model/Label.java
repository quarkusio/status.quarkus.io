package io.quarkus.status.model;

public record Label(String name, String open, String closed) {

    public String toCsv() {
        return name + "," + open + "," + closed;
    }
}
