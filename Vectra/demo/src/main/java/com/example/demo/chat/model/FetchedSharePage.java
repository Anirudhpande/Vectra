package com.example.demo.chat.model;
import java.net.URI;
public record FetchedSharePage(URI finalUri, int statusCode, String contentType, String body) { }
