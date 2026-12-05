
package com.example.demo.imagegeneration.controller;

import com.example.demo.imagegeneration.core.ImageModel;
import com.example.demo.imagegeneration.service.ImageModelDiscoveryService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/images")
public class ImageModelController {

    private final ImageModelDiscoveryService discoveryService;

    public ImageModelController(
            ImageModelDiscoveryService discoveryService
    ) {
        this.discoveryService = discoveryService;
    }

    @GetMapping("/models")
    public List<ImageModel> getAvailableModels(
            @RequestParam String credentialId,
            Authentication authentication
    ) throws Exception {

        return discoveryService.getAvailableModels(
                credentialId,
                authentication
        );
    }
}
