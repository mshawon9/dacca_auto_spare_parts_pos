package com.daccaauto.pos.controller;

import com.daccaauto.pos.dto.brand.BrandResponse;
import com.daccaauto.pos.dto.vehicle.VehicleMakeResponse;
import com.daccaauto.pos.dto.vehicle.VehicleModelResponse;
import com.daccaauto.pos.service.BrandService;
import com.daccaauto.pos.service.VehicleMakeService;
import com.daccaauto.pos.service.VehicleModelService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/lookups")
@RequiredArgsConstructor
public class LookupApiController {

    private final BrandService brandService;

    private final VehicleMakeService vehicleMakeService;

    private final VehicleModelService vehicleModelService;

    @GetMapping("/brands")
    public List<BrandResponse> getBrands() {
        return brandService.getAll();
    }

    @GetMapping("/vehicle-makes")
    public List<VehicleMakeResponse> getVehicleMakes() {
        return vehicleMakeService.getAll();
    }

    @GetMapping("/vehicle-models")
    public List<VehicleModelResponse> getVehicleModelsByMake(@RequestParam Long makeId) {
        return vehicleModelService.getAll(makeId);
    }


}
