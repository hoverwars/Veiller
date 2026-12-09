using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Veiller.Api.Data.Migrations
{
    /// <inheritdoc />
    public partial class LocationAndZone : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<string>(
                name: "ZoneLabel",
                table: "circles",
                type: "character varying(40)",
                maxLength: 40,
                nullable: true);

            migrationBuilder.AddColumn<double>(
                name: "ZoneLatitude",
                table: "circles",
                type: "double precision",
                nullable: true);

            migrationBuilder.AddColumn<double>(
                name: "ZoneLongitude",
                table: "circles",
                type: "double precision",
                nullable: true);

            migrationBuilder.AddColumn<int>(
                name: "ZoneRadiusMeters",
                table: "circles",
                type: "integer",
                nullable: false,
                defaultValue: 0);

            migrationBuilder.CreateTable(
                name: "location_readings",
                columns: table => new
                {
                    ElderId = table.Column<string>(type: "character varying(128)", maxLength: 128, nullable: false),
                    Time = table.Column<DateTime>(type: "timestamp with time zone", nullable: false),
                    Latitude = table.Column<double>(type: "double precision", nullable: false),
                    Longitude = table.Column<double>(type: "double precision", nullable: false),
                    AccuracyMeters = table.Column<int>(type: "integer", nullable: true)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_location_readings", x => new { x.ElderId, x.Time });
                    table.ForeignKey(
                        name: "FK_location_readings_users_ElderId",
                        column: x => x.ElderId,
                        principalTable: "users",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropTable(
                name: "location_readings");

            migrationBuilder.DropColumn(
                name: "ZoneLabel",
                table: "circles");

            migrationBuilder.DropColumn(
                name: "ZoneLatitude",
                table: "circles");

            migrationBuilder.DropColumn(
                name: "ZoneLongitude",
                table: "circles");

            migrationBuilder.DropColumn(
                name: "ZoneRadiusMeters",
                table: "circles");
        }
    }
}
