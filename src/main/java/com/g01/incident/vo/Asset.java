package com.g01.incident.vo;

public record Asset(long id, String assetCode, String assetName, String category, int criticality,
                    String ownerName, int slaResponseMin, int status) {}
